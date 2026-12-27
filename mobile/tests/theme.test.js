const {test}=require('node:test');
const assert=require('node:assert/strict');
const {light,dark,resolveAppearance}=require('../themeTokens');
function luminance(hex){
  const channels=hex.slice(1).match(/../g).map(s=>parseInt(s,16)/255).map(v=>v<=0.04045?v/12.92:((v+0.055)/1.055)**2.4);
  return channels[0]*0.2126+channels[1]*0.7152+channels[2]*0.0722;
}
function contrast(a,b){const values=[luminance(a),luminance(b)].sort((x,y)=>y-x);return (values[0]+0.05)/(values[1]+0.05);}
test('System resolves OS changes and explicit choices override the OS',()=>{
  assert.equal(resolveAppearance('system','dark'),'dark');
  assert.equal(resolveAppearance('system','light'),'light');
  assert.equal(resolveAppearance('light','dark'),'light');
  assert.equal(resolveAppearance('dark','light'),'dark');
  assert.equal(resolveAppearance('system',null),'light');
});
test('normal text, input text, links, status and card text have readable theme contrast',()=>{
  for(const theme of [light,dark]){
    for(const field of ['ink','muted','link','danger','green'])
      assert.ok(contrast(theme[field],theme.background)>=4.5,field+' on background');
    assert.ok(contrast(theme.ink,theme.surface)>=4.5);
    assert.ok(contrast(theme.onCard,theme.card)>=4.5);
    assert.ok(contrast(theme.cardMuted,theme.card)>=4.5);
  }
  assert.ok(contrast(dark.border,dark.surface)>=3);
});
