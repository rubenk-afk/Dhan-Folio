import * as Notifications from 'expo-notifications';
import * as SecureStore from 'expo-secure-store';
import {Platform} from 'react-native';

Notifications.setNotificationHandler({handleNotification:async()=>({
  shouldShowBanner:true,shouldShowList:true,shouldPlaySound:false,shouldSetBadge:false
})});
let sequence=Promise.resolve();
function serialize(action) {
  const next=sequence.then(action);sequence=next.catch(()=>{});return next;
}
async function cancel() {
  const scheduled=await Notifications.getAllScheduledNotificationsAsync();
  for(const item of scheduled)
    if(item.identifier.startsWith('dhan-recurring-')) await Notifications.cancelScheduledNotificationAsync(item.identifier);
}
async function schedule(plans) {
  const desired=plans.filter(plan=>!plan.paused).map(plan=>{
    const date=new Date(new Date(plan.nextDate+'T09:00:00+05:30').getTime()-plan.reminderDays*86400000);
    return {identifier:'dhan-recurring-'+plan.id,date,signature:plan.nextDate+':'+plan.reminderDays};
  }).filter(item=>item.date.getTime()>Date.now()).sort((a,b)=>a.date-b.date).slice(0,50);
  const scheduled=await Notifications.getAllScheduledNotificationsAsync();
  const recurring=scheduled.filter(item=>item.identifier.startsWith('dhan-recurring-'));
  for(const item of recurring) {
    if(!desired.some(next=>next.identifier===item.identifier && next.signature===item.content.data?.signature))
      await Notifications.cancelScheduledNotificationAsync(item.identifier);
  }
  for(const item of desired) {
    if(recurring.some(previous=>previous.identifier===item.identifier && previous.content.data?.signature===item.signature))
      continue;
    await Notifications.scheduleNotificationAsync({
      identifier:item.identifier,
      content:{title:'Recurring entry reminder',body:'Open Dhan Folio to review an upcoming ledger entry.',
        data:{signature:item.signature}},
      trigger:{type:Notifications.SchedulableTriggerInputTypes.DATE,date:item.date,channelId:'recurring'}
    });
  }
}
export const nativeReminders=true;
export function enable(owner,plans) {
  return serialize(async()=>{
    if(Platform.OS==='android') await Notifications.setNotificationChannelAsync('recurring',{
      name:'Recurring transactions',importance:Notifications.AndroidImportance.DEFAULT
    });
    const result=await Notifications.requestPermissionsAsync();
    if(result.status!=='granted') throw Error('Notification permission was declined. Due reminders remain available in the app.');
    await SecureStore.setItemAsync('folio.remindersOwner',owner);
    await schedule(plans);
  });
}
export function refresh(owner,plans) {
  return serialize(async()=>{
    const enabled=await SecureStore.getItemAsync('folio.remindersOwner');
    if(enabled!==owner) {
      if(enabled) {await cancel();await SecureStore.deleteItemAsync('folio.remindersOwner');}
      return;
    }
    const permission=await Notifications.getPermissionsAsync();
    if(permission.status==='granted') await schedule(plans);
    else await cancel();
  });
}
export function stop() {
  return serialize(async()=>{
    await SecureStore.deleteItemAsync('folio.remindersOwner');await cancel();
  });
}
