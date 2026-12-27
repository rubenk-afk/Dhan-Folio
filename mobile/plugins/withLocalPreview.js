const {withAndroidManifest,withDangerousMod}=require('expo/config-plugins');
const fs=require('node:fs/promises');
const path=require('node:path');

// Only the explicitly requested local preview build uses the Mac backend over USB forwarding.
module.exports=function withLocalPreview(config) {
  if(process.env.FOLIO_LOCAL_PREVIEW!=='true') return config;
  config=withAndroidManifest(config,mod=>{
    mod.modResults.manifest.application[0].$['android:networkSecurityConfig']='@xml/folio_local_preview';
    return mod;
  });
  return withDangerousMod(config,['android',async mod=>{
    const directory=path.join(mod.modRequest.platformProjectRoot,'app/src/main/res/xml');
    await fs.mkdir(directory,{recursive:true});
    await fs.writeFile(path.join(directory,'folio_local_preview.xml'),
      '<?xml version="1.0" encoding="utf-8"?>\n'+
      '<network-security-config>\n'+
      '  <base-config cleartextTrafficPermitted="false"/>\n'+
      '  <domain-config cleartextTrafficPermitted="true">\n'+
      '    <domain includeSubdomains="false">127.0.0.1</domain>\n'+
      '    <domain includeSubdomains="false">localhost</domain>\n'+
      '  </domain-config>\n'+
      '</network-security-config>\n');
    return mod;
  }]);
};
