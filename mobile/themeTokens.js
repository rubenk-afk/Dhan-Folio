const light={
  background:'#faf7ef',surface:'#fffdf8',ink:'#39251c',muted:'#796960',green:'#24694e',
  border:'#d8cdbf',link:'#875031',danger:'#9a4226',card:'#43291e',onCard:'#fff8eb',
  cardMuted:'#ebd6c2',cardBorder:'#735443',grid:'#8b613009',
  expenseBackground:'#f6e7dc',incomeBackground:'#e5eee1',transferBackground:'#eee8d9'
};
const dark={
  background:'#1c1916',surface:'#28231e',ink:'#f1e8dc',muted:'#c1b3a3',green:'#a1d3ad',
  border:'#8f7c68',link:'#edbc91',danger:'#f4b49d',card:'#35271f',onCard:'#fff3e5',
  cardMuted:'#e6cdb6',cardBorder:'#795f4c',grid:'#f5dcb00c',
  expenseBackground:'#412a23',incomeBackground:'#24382b',transferBackground:'#342d24'
};
function resolveAppearance(preference,system){
  return preference==='system' ? (system==='dark'?'dark':'light') : preference;
}
module.exports={light,dark,resolveAppearance};
