async function readPickedText(result,{web=false,NativeFile,extension,mimeTypes,maxBytes}){
  if(!result || result.canceled)return null;
  if(!Array.isArray(result.assets) || result.assets.length!==1)
    throw Error('Choose one '+extension.toUpperCase()+' file.');
  const asset=result.assets[0];
  if(typeof asset?.name!=='string' || /[/\\\x00-\x1f]/.test(asset.name) ||
      !asset.name.toLowerCase().endsWith('.'+extension))
    throw Error('Choose a file whose name ends in .'+extension+'.');
  if(asset.mimeType && !mimeTypes.includes(asset.mimeType.toLowerCase()))
    throw Error('Choose a '+extension.toUpperCase()+' text file, not another document type.');
  function checkedSize(size){
    if(size==null)return null;
    if(!Number.isSafeInteger(size) || size<1 || size>maxBytes)
      throw Error('Choose a nonempty '+extension.toUpperCase()+' file no larger than '+(maxBytes/1_000_000)+' MB.');
    return size;
  }
  checkedSize(asset.size);
  const file=web?(asset.file||result.output?.[0]):new NativeFile(asset.uri);
  if(!file || typeof file.text!=='function')throw Error('This file could not be read on this device.');
  if(checkedSize(file.size)==null && checkedSize(asset.size)==null)
    throw Error('The selected file size is unknown. Choose a local file.');
  const text=await file.text();
  if(typeof text!=='string' || text.length>maxBytes || /[\u0000\uFFFD]/.test(text))
    throw Error('Choose a UTF-8 '+extension.toUpperCase()+' text file no larger than '+(maxBytes/1_000_000)+' MB.');
  return {name:asset.name,text};
}
module.exports={readPickedText};
