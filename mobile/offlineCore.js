// Network calls use the existing transaction API. Every queued payload is immutable.
const validExpiry=value=>Number.isFinite(Date.parse(value)) && Date.parse(value)>Date.now();
const {ledgerFromNative,reviewForeignCorrection}=require('./foreignCorrection');
function foreignSnapshot(payload,accounts,ledgerCurrency){
  if(!payload.nativeAmount)return null;
  const id=payload.type==='EXPENSE'?payload.sourceAccountId:payload.destinationAccountId;
  const account=accounts.find(row=>String(row.id)===String(id));
  if(!['EXPENSE','INCOME'].includes(payload.type) || !account || account.archived ||
      account.type==='CREDIT_CARD' || !account.currency || account.currency===ledgerCurrency)
    throw Error('Reconnect and choose an active foreign account before saving.');
  const quote=ledgerFromNative(String(payload.nativeAmount),String(payload.ledgerPerNative||''));
  if(quote.amount!==payload.amount)throw Error('Reporting amount must match native amount × explicit manual rate.');
  const date=String(payload.conversionDate||'');
  const occurred=new Date(payload.occurredAt);
  const parts=new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Kolkata',year:'numeric',month:'2-digit',day:'2-digit'}).format(occurred);
  const parsed=new Date(date+'T00:00:00Z');
  if(!Number.isFinite(occurred.valueOf()) || !/^\d{4}-\d{2}-\d{2}$/.test(date) ||
      !Number.isFinite(parsed.valueOf()) || parsed.toISOString().slice(0,10)!==date || date>parts)
    throw Error('Choose a valid manual rate date no later than the transaction date.');
  return {accountId:id,currency:account.currency};
}
class OfflineLedger {
  constructor(storage, api, exclusive = action => action()) {
    this.storage = storage;
    this.api = api;
    this.exclusive = exclusive;
  }
  key(owner) { return 'owner.' + owner; }
  async connect(session) {
    return this.exclusive(async () => {
      const profile = await this.api.request('profile', session);
      const sessions = await this.api.request('profile/sessions', session);
      const current = sessions.find(row => row.id === session.sessionId);
      if (!current || !validExpiry(current.expiresAt) || !profile.onboarded)
        throw Error('Finish setup and sign in online before using offline transactions.');
      const owner = profile.id;
      if (!owner) throw Error('Update the backend before enabling offline transactions.');
      const cached = await this.storage.read(this.key(owner));
      const [dashboard, categories, transactions, trash] = await Promise.all([
        this.api.dashboard(session), this.api.request('categories', session),
        this.api.request('transactions', session), this.api.request('transactions/trash', session)
      ]);
      const state = {owner, profile, dashboard, categories,
        transactions:transactions.slice(0,100), trash:trash.slice(0,100), pending:cached?.pending || [],
        savedAt:Date.now()};
      await this.storage.write(this.key(owner), state);
      await this.storage.write('active', {owner, sessionId:session.sessionId, expiresAt:current.expiresAt});
      return state;
    });
  }
  async offline() {
    return this.exclusive(async () => {
      const hint = await this.storage.read('active');
      if (!hint || !validExpiry(hint.expiresAt)) return null;
      const state = await this.storage.read(this.key(hint.owner));
      return state && Date.now() >= state.savedAt - 60000 ? {session:{sessionId:hint.sessionId}, state} : null;
    });
  }
  async read(owner) { return this.storage.read(this.key(owner)); }
  async cacheTransactions(owner,showTrash,rows) {
    return this.exclusive(async()=>{
      const state=await this.verifiedState(owner);
      const next={...state,[showTrash?'trash':'transactions']:rows.slice(0,100)};
      await this.storage.write(this.key(owner),next);
      return next;
    });
  }
  async verifiedState(owner) {
    const hint = await this.storage.read('active');
    if (!hint || hint.owner !== owner || !validExpiry(hint.expiresAt))
      throw Error('Sign in online before saving another offline entry.');
    const state=await this.read(owner);
    if(!state || state.owner!==owner) throw Error('Reconnect before saving an offline entry.');
    return state;
  }
  async enqueue(owner, payload) {
    return this.exclusive(async () => {
      const state = await this.verifiedState(owner);
      const existing = state.pending.find(row => row.payload.clientRequestId === payload.clientRequestId);
      if (existing) {
        if (JSON.stringify(existing.payload) !== JSON.stringify(payload)) throw Error('This entry already has saved details.');
        return state;
      }
      if (state.pending.length >= 100) throw Error('Sync your 100 pending entries before adding more.');
      const foreign=foreignSnapshot(payload,state.dashboard.accounts,state.profile.currency);
      const next = {...state, pending:[...state.pending, {payload:JSON.parse(JSON.stringify(payload)),
        ...(foreign?{foreign}:{}),status:'queued'}]};
      await this.storage.write(this.key(owner), next);
      return next;
    });
  }
  async enqueueMutation(owner, mutation) {
    return this.exclusive(async () => {
      const state=await this.verifiedState(owner);
      const {kind,id,payload}=mutation;
      if(!['edit','foreign-edit','trash','restore'].includes(kind) || !Number.isSafeInteger(Number(id)) || Number(id)<=0 ||
          !payload?.clientOperationId || !Number.isSafeInteger(payload.expectedRevision) || payload.expectedRevision<0)
        throw Error('Invalid offline correction.');
      const key=String(payload.clientOperationId);
      const saved=state.pending.find(row=>row.payload.clientOperationId===key);
      if(saved) {
        if(saved.kind!==kind || String(saved.id)!==String(id) || JSON.stringify(saved.payload)!==JSON.stringify(payload))
          throw Error('This operation ID already has saved details.');
        return state;
      }
      if(state.pending.some(row=>row.kind && String(row.id)===String(id)))
        throw Error('Sync or resolve the earlier change to this transaction first.');
      if(state.pending.length>=100) throw Error('Sync your 100 pending entries before adding more.');
      const record=(kind==='restore'?state.trash:state.transactions)?.find(row=>String(row.id)===String(id));
      if(!record || record.revision!==payload.expectedRevision)
        throw Error('This transaction is not in the saved snapshot. Reconnect and review it first.');
      if(record.paymentSource!=='MANUAL')
        throw Error('Only ordinary manual transactions can be corrected offline.');
      let foreign=null;
      if(record.nativeAmount){
        if(kind==='edit' || !['EXPENSE','INCOME'].includes(record.type) || !record.nativeCurrency ||
            record.nativeCurrency===state.profile.currency)
          throw Error('Foreign amount and rate changes need online review.');
        const accountId=record.type==='EXPENSE'?record.sourceAccountId:record.destinationAccountId;
        const account=state.dashboard.accounts.find(row=>String(row.id)===String(accountId));
        if(!account || account.archived || account.type==='CREDIT_CARD' || account.currency!==record.nativeCurrency)
          throw Error('Reconnect and review the original foreign account before saving.');
        foreign={accountId,currency:record.nativeCurrency,nativeAmount:record.exactNativeAmount||String(record.nativeAmount),
          amount:record.exactAmount||String(record.amount)};
        if(kind==='foreign-edit'){
          const quote=reviewForeignCorrection(record,state.dashboard.accounts,state.profile.currency,payload);
          if(String(quote.accountId)!==String(payload.accountId) || quote.nativeAmount!==payload.nativeAmount ||
              quote.amount!==payload.amount || quote.ledgerPerNative!==payload.ledgerPerNative ||
              quote.conversionDate!==payload.conversionDate)
            throw Error('Foreign correction changed after review. Review the exact amounts again.');
          foreign={...foreign,targetAccountId:quote.accountId,
            originalRate:String(record.ledgerPerNative),originalRateDate:record.conversionDate,
            occurredAt:record.occurredAt,categoryId:record.categoryId??null};
        }
      }else if(kind==='foreign-edit'){
        throw Error('Only an unlinked manual foreign income or expense can use this correction.');
      }
      if(kind==='edit' && (!/^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(String(payload.amount)) ||
          Number(payload.amount)<=0 || !String(payload.description||'').trim()))
        throw Error('Enter a positive amount and description before saving.');
      const entry=JSON.parse(JSON.stringify({kind,id,payload,...(foreign?{foreign}:{}),status:'queued'}));
      const next={...state,pending:[...state.pending,entry]};
      await this.storage.write(this.key(owner),next);
      return next;
    });
  }
  async sync(owner, session) {
    return this.exclusive(async () => {
      const identity = await this.api.request('profile', session);
      if (identity.id !== owner) throw Error('Sign in to the original account to sync these entries.');
      const sessions=await this.api.request('profile/sessions',session);
      const current=sessions.find(row=>row.id===session.sessionId);
      if(!current || !validExpiry(current.expiresAt))
        throw Object.assign(Error('Sign in again before syncing saved changes.'),{status:401});
      let state = await this.read(owner);
      for (const entry of state.pending) {
        if (entry.status === 'blocked') break;
        try {
          if(!entry.kind){
            if(entry.foreign){
              const current=await this.api.request('accounts',session);
              const account=current.find(row=>String(row.id)===String(entry.foreign.accountId));
              if(!account || account.archived || account.currency!==entry.foreign.currency)
                throw Object.assign(Error('Foreign account changed; review this queued entry online.'),{status:409});
              foreignSnapshot(entry.payload,[account],identity.currency);
            }
            await this.api.record(session,entry.payload);
          }
          else {
            if(entry.foreign){
              const accounts=await this.api.request('accounts',session);
              const oldAccount=accounts.find(row=>String(row.id)===String(entry.foreign.accountId));
              const target=entry.kind==='foreign-edit'?accounts.find(row=>String(row.id)===String(entry.foreign.targetAccountId)):oldAccount;
              if(!oldAccount || oldAccount.archived || oldAccount.currency!==entry.foreign.currency ||
                  !target || target.archived || target.currency!==entry.foreign.currency)
                throw Object.assign(Error('Foreign account changed; review this queued operation online.'),{status:409});
              if(entry.kind==='foreign-edit'){
                const current=await this.api.request('transactions/'+entry.id,session);
                const originalAccount=current.type==='EXPENSE'?current.sourceAccountId:current.destinationAccountId;
                if(current.revision===entry.payload.expectedRevision &&
                    (String(originalAccount)!==String(entry.foreign.accountId) ||
                     current.nativeCurrency!==entry.foreign.currency ||
                     String(current.exactNativeAmount||current.nativeAmount)!==entry.foreign.nativeAmount ||
                     String(current.exactAmount||current.amount)!==entry.foreign.amount ||
                     String(current.ledgerPerNative)!==entry.foreign.originalRate ||
                     current.conversionDate!==entry.foreign.originalRateDate ||
                     current.occurredAt!==entry.foreign.occurredAt ||
                     (current.categoryId??null)!==entry.foreign.categoryId ||
                     current.paymentSource!=='MANUAL'))
                  throw Object.assign(Error('Original foreign transaction changed; review it online.'),{status:409});
              }
            }
            const path='transactions/'+entry.id;
            await this.api.request(entry.kind==='edit'?path+'/financial':entry.kind==='foreign-edit'?path+'/foreign-financial':
                entry.kind==='restore'?path+'/restore':path,
              session,entry.payload,['edit','foreign-edit'].includes(entry.kind)?'PATCH':entry.kind==='trash'?'DELETE':'POST');
          }
        } catch (error) {
          if (error.status >= 400 && error.status < 500 && error.status !== 401 && error.status !== 429) {
            let latest=null;
            if(entry.kind && error.status===409) {
              try {latest=await this.api.request('transactions/'+entry.id,session);}
              catch(e) {if(e.status===404) {
                try {latest=(await this.api.request('transactions/trash',session)).find(row=>String(row.id)===String(entry.id))||null;}
                catch(_) { /* Keep the queued request for manual review. */ }
              }}
            }
            state = {...state, pending:state.pending.map(row => row === entry ?
              {...row, status:'blocked', error:error.message, code:error.status, latest} : row)};
            await this.storage.write(this.key(owner), state);
            return state;
          }
          throw error;
        }
        state = {...state, pending:state.pending.filter(row => row !== entry)};
        await this.storage.write(this.key(owner), state);
      }
      const [dashboard, categories, transactions, trash] = await Promise.all([
        this.api.dashboard(session), this.api.request('categories', session),
        this.api.request('transactions', session),this.api.request('transactions/trash',session)
      ]);
      state = {...state, dashboard, categories, transactions:transactions.slice(0,100),
        trash:trash.slice(0,100), profile:identity, savedAt:Date.now()};
      await this.storage.write(this.key(owner), state);
      return state;
    });
  }
  async resolve(owner, id, discard) {
    return this.exclusive(async () => {
      const state = await this.verifiedState(owner);
      const entry = state.pending.find(row => (row.payload.clientRequestId || row.payload.clientOperationId) === id);
      if (!entry || entry.status !== 'blocked') throw Error('Only a rejected entry can be retried or removed.');
      if(!discard && (entry.kind || entry.foreign) && [404,409,410].includes(entry.code))
        throw Error('Review the latest server entry and make a new change. This saved operation cannot overwrite it.');
      const pending = discard ? state.pending.filter(row => row !== entry) :
        state.pending.map(row => row === entry ? {...row, status:'queued', error:undefined} : row);
      const next = {...state, pending};
      await this.storage.write(this.key(owner), next);
      return next;
    });
  }
  async forget() {
    return this.exclusive(() => this.storage.write('active', null));
  }
  async purge(owner) {
    return this.exclusive(async()=>{
      await this.storage.erase('active');
      await this.storage.erase(this.key(owner));
    });
  }
}
module.exports = {OfflineLedger};
