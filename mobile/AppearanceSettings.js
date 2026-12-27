import React,{useState} from 'react';
import {View} from 'react-native';
import {Text,Button,useTheme} from './ui';
export default function AppearanceSettings(){
  const {s,preference,mode,ready,appearanceError,chooseAppearance}=useTheme();
  const [error,setError]=useState('');
  return <View style={s.item}>
    <Text style={s.section}>Appearance</Text>
    <Text style={s.muted}>Choose Light, Dark, or follow your device.</Text>
    <View style={{flexDirection:'row',gap:16}}>
      {['light','dark','system'].map(value=><Button key={value} label={value+' appearance'}
        role="radio" selected={preference===value} disabled={!ready} style={s.link}
        onPress={async()=>{try{await chooseAppearance(value);setError('');}catch{setError('Appearance could not be saved.');}}}>
        <Text style={s.linkText}>{preference===value?'✓ ':''}{value[0].toUpperCase()+value.slice(1)}</Text>
      </Button>)}
    </View>
    <Text style={s.muted}>Currently {mode}</Text>
    {!!(error||appearanceError) && <Text style={s.warning}>{error||appearanceError}</Text>}
  </View>;
}
