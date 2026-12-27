import React, {createContext,useContext,useEffect,useState} from 'react';
import { Platform, Pressable, StyleSheet, Text as NativeText, TextInput as NativeInput, useColorScheme, Appearance } from 'react-native';

import {readAppearance,writeAppearance} from './appearanceStorage';
import {light,dark,resolveAppearance} from './themeTokens';

const ink = '#39251c', muted = '#796960', cream = '#faf7ef', green = '#24694e';
const serif = Platform.select({android:'serif',ios:'Georgia',web:'Georgia, serif'});
const row = {flexDirection:'row',alignItems:'center'};
const spread = {...row,justifyContent:'space-between'};

function Button({label, children, style, onPress, disabled=false, role="button", selected}) {
  return <Pressable accessibilityRole={role} accessibilityLabel={label} accessibilityState={{disabled, ...(selected===undefined?{}:role==='radio'?{checked:selected}:{selected})}} onPress={onPress}
    disabled={disabled} style={({pressed})=>[style, {opacity:disabled ? .42 : pressed ? .65 : 1}]}>
    {children}
  </Pressable>;
}

const s = StyleSheet.create({
  main:{width:'100%',maxWidth:506,alignSelf:'center',paddingHorizontal:21,paddingTop:16,paddingBottom:42},
  logo:{backgroundColor:ink,color:cream,fontFamily:serif,fontSize:17,borderRadius:12,width:38,lineHeight:38,textAlign:'center',overflow:'hidden'},
  brand:{fontFamily:serif,fontSize:25,letterSpacing:-.8,color:ink},
  heading:{fontFamily:serif,fontSize:32,color:ink,marginTop:24,marginBottom:10},
  section:{fontFamily:serif,fontSize:24,color:ink,letterSpacing:-.4},
  muted:{fontSize:13,lineHeight:19,color:muted},
  title:{fontWeight:'600',fontSize:15,color:ink,lineHeight:22},
  card:{backgroundColor:'#43291e',borderRadius:24,overflow:'hidden',paddingHorizontal:21,paddingTop:12,paddingBottom:22,marginTop:18,marginBottom:14},
  orbit:{position:'absolute',borderWidth:1,borderColor:'#ffffff12',borderRadius:200},
  balanceLabel:{color:'#ebd6c2',fontSize:14},
  balance:{color:'#fff8eb',fontFamily:serif,fontSize:43,letterSpacing:-1,marginBottom:22},
  subBalance:{color:'#fff8eb',fontSize:17,fontWeight:'500',marginTop:6},
  currency:{...row,gap:4,borderRadius:20,backgroundColor:'#6c4d3d',paddingHorizontal:13,height:38},
  mini:{width:44,height:44,justifyContent:'center',alignItems:'center'},
  action:{alignItems:'center',justifyContent:'center',paddingVertical:15,flex:1,borderRadius:17,gap:7},
  total:{fontSize:21,fontWeight:'500',marginTop:5,fontVariant:['tabular-nums']},
  item:{borderBottomWidth:1,borderColor:'#e7dfd2',paddingVertical:14},
  circle:{height:42,width:42,alignItems:'center',justifyContent:'center',borderRadius:21,backgroundColor:'#efe9de'},
  link:{paddingVertical:13,paddingHorizontal:4},
  linkText:{color:'#875031',fontSize:14,fontWeight:'600'},
  field:{color:ink,fontSize:15,fontWeight:'500',marginTop:22,marginBottom:8},
  input:{padding:15,borderWidth:1,borderColor:'#d8cdbf',backgroundColor:'#fffdf8',color:ink,fontSize:17,borderRadius:14},
  warning:{color:'#9a4226',marginTop:16,lineHeight:21},
  primary:{backgroundColor:ink,borderRadius:16,padding:17,marginTop:24,alignItems:'center'},
  primaryText:{fontWeight:'600',fontSize:16,color:cream},
  secondary:{alignItems:'center',paddingVertical:16},
  foot:{textAlign:'center',fontSize:12,lineHeight:19,marginTop:22,color:muted}
});

export { ink, muted, cream, green, serif, row, spread, Button, s };


function createTheme(palette) {
  const themed={...s};
  for(const name of ['brand','heading','section','title','field']) themed[name]={...StyleSheet.flatten(s[name]),color:palette.ink};
  for(const name of ['muted','foot']) themed[name]={...StyleSheet.flatten(s[name]),color:palette.muted};
  themed.logo={...StyleSheet.flatten(s.logo),backgroundColor:palette.ink,color:palette.background};
  themed.card={...StyleSheet.flatten(s.card),backgroundColor:palette.card};
  themed.balanceLabel={...StyleSheet.flatten(s.balanceLabel),color:palette.cardMuted};
  for(const name of ['balance','subBalance']) themed[name]={...StyleSheet.flatten(s[name]),color:palette.onCard};
  themed.item={...StyleSheet.flatten(s.item),borderColor:palette.border};
  themed.circle={...StyleSheet.flatten(s.circle),backgroundColor:palette.transferBackground};
  themed.linkText={...StyleSheet.flatten(s.linkText),color:palette.link};
  themed.warning={...StyleSheet.flatten(s.warning),color:palette.danger};
  themed.input={...StyleSheet.flatten(s.input),backgroundColor:palette.surface,color:palette.ink,borderColor:palette.border};
  themed.primary={...StyleSheet.flatten(s.primary),backgroundColor:palette.ink};
  themed.primaryText={...StyleSheet.flatten(s.primaryText),color:palette.background};
  return {s:themed,ink:palette.ink,muted:palette.muted,cream:palette.background,green:palette.green,
    serif,row,spread,palette,onCard:palette.onCard};
}
const lightTheme=createTheme(light);
const darkTheme=createTheme(dark);
const AppearanceContext=createContext({...lightTheme,preference:'system',mode:'light',ready:false});
export function AppearanceProvider({children}) {
  const system=useColorScheme();
  const [preference,setPreference]=useState('system');
  const [ready,setReady]=useState(false);
  const [appearanceError,setError]=useState('');
  useEffect(()=>{
    let active=true;
    readAppearance().then(value=>{
      if(active && ['light','dark','system'].includes(value))setPreference(value);
    }).catch(()=>{if(active)setError('Appearance could not be read from this device.');})
      .finally(()=>{if(active)setReady(true);});
    return ()=>{active=false;};
  },[]);
  async function chooseAppearance(value) {
    if(!['light','dark','system'].includes(value)) return;
    await writeAppearance(value);
    setPreference(value);setError('');
  }
  useEffect(()=>{
    if(Platform.OS!=='web' && ready)
      Appearance.setColorScheme(preference==='system'?'unspecified':preference);
  },[preference,ready]);
  const mode=resolveAppearance(preference,system);
  useEffect(()=>{
    if(Platform.OS==='web') {
      document.documentElement.style.colorScheme=mode;
      document.documentElement.style.backgroundColor=(mode==='dark'?dark:light).background;
    }
  },[mode]);
  return <AppearanceContext.Provider value={{...(mode==='dark'?darkTheme:lightTheme),
    preference,mode,ready,appearanceError,chooseAppearance}}>{children}</AppearanceContext.Provider>;
}
export const useTheme=()=>useContext(AppearanceContext);
export function Text({style,...props}) {
  const theme=useTheme();
  return <NativeText {...props} style={[{color:theme.ink},style]}/>;
}
export function TextInput({style,...props}) {
  const theme=useTheme();
  return <NativeInput placeholderTextColor={theme.muted} selectionColor={theme.palette.link}
    keyboardAppearance={theme.mode} {...props} style={[{color:theme.ink},style]}/>;
}
