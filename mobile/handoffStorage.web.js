// External UPI app handoff is Android-only. Web never stores a payment draft.
export async function readHandoff(){return null;}
export async function writeHandoff(){throw Error('Open Dhan Folio on Android to pay in a UPI app.');}
export async function clearHandoff(){}
