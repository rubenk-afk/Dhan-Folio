import React from 'react';
import {View, StyleSheet} from 'react-native';
import {Text,useTheme} from './ui';
import Feather from '@expo/vector-icons/Feather';
import {Button,ink,muted,cream,} from './ui';

const tabs=[
  ['Home','home'],
  ['Activity','list'],
  ['Pay','credit-card'],
  ['Insights','bar-chart-2'],
  ['Profile','user']
];

export default function TabBar({selected,onSelect,disabled=false}) {
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  return <View accessibilityRole="tablist" style={[styles.bar,{backgroundColor:cream,borderColor:palette.border}]}>
    {tabs.map(([name,icon])=><Button key={name} disabled={disabled} role="tab" selected={selected===name} label={name+' tab'} style={styles.tab}
      onPress={()=>onSelect(name)}>
      <Feather name={icon} size={20} color={selected===name?ink:muted}/>
      <Text style={[styles.label,{color:selected===name?ink:muted},selected===name && {fontWeight:"700"}]}>{name}</Text>
    </Button>)}
  </View>;
}

const styles=StyleSheet.create({
  bar:{flexDirection:'row',backgroundColor:cream,borderTopWidth:1,borderColor:'#e6dacc',
    paddingHorizontal:8,paddingTop:7,paddingBottom:9},
  tab:{flex:1,alignItems:'center',justifyContent:'center',minHeight:50,gap:4},
  label:{fontSize:11,color:muted},
  active:{color:ink,fontWeight:'700'}
});
