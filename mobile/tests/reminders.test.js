const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const babel=require('@babel/core');

function fixture() {
  const scheduled=new Map([['another-feature',{identifier:'another-feature',content:{}}]]);
  const stored=new Map();
  let granted=true,created=0,cancelled=0;
  const notifications={
    setNotificationHandler(){},
    AndroidImportance:{DEFAULT:3},
    SchedulableTriggerInputTypes:{DATE:'date'},
    async getAllScheduledNotificationsAsync(){return [...scheduled.values()];},
    async cancelScheduledNotificationAsync(id){cancelled++;scheduled.delete(id);},
    async scheduleNotificationAsync(item){created++;scheduled.set(item.identifier,item);},
    async setNotificationChannelAsync(){},
    async requestPermissionsAsync(){return {status:granted?'granted':'denied'};},
    async getPermissionsAsync(){return {status:granted?'granted':'denied'};}
  };
  const secure={
    async getItemAsync(key){return stored.get(key) || null;},
    async setItemAsync(key,value){stored.set(key,value);},
    async deleteItemAsync(key){stored.delete(key);}
  };
  const code=babel.transformSync(fs.readFileSync(require.resolve('../reminders.js'),'utf8'),{
    configFile:false,babelrc:false,plugins:['@babel/plugin-transform-modules-commonjs']
  }).code;
  const exports={};
  vm.runInNewContext(code,{exports,require:name=>({
    'expo-notifications':notifications,'expo-secure-store':secure,'react-native':{Platform:{OS:'android'}}
  })[name]});
  return {module:exports,scheduled,deny:()=>granted=false,created:()=>created,cancelled:()=>cancelled};
}
const plans=[{id:1,nextDate:'2099-06-10',reminderDays:3,paused:false}];

test('refresh preserves an existing reminder and updates changed or paused plans',async()=>{
  const f=fixture();
  await f.module.enable('owner',plans);
  assert.equal(f.created(),1);
  assert.equal(f.scheduled.get('dhan-recurring-1').trigger.date.toISOString(),'2099-06-07T03:30:00.000Z');
  await f.module.refresh('owner',plans);
  assert.equal(f.created(),1);
  assert.equal(f.cancelled(),0);
  await f.module.refresh('owner',[{...plans[0],reminderDays:1}]);
  assert.equal(f.created(),2);
  assert.equal(f.cancelled(),1);
  await f.module.refresh('owner',[{...plans[0],paused:true}]);
  assert.ok(!f.scheduled.has('dhan-recurring-1'));
  assert.ok(f.scheduled.has('another-feature'));
});

test('permission denial and sign-out leave no recurring notifications',async()=>{
  const f=fixture();
  f.deny();
  await assert.rejects(f.module.enable('owner',plans),/declined/);
  assert.equal(f.created(),0);
  const active=fixture();
  await active.module.enable('owner',plans);
  await active.module.stop();
  assert.ok(!active.scheduled.has('dhan-recurring-1'));
  assert.ok(active.scheduled.has('another-feature'));
});
