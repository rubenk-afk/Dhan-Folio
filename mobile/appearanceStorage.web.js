const key='dhan-appearance-v1';
export async function readAppearance(){return localStorage.getItem(key);}
export async function writeAppearance(value){localStorage.setItem(key,value);}
