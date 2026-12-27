// Network calls use the existing transaction API. Every queued payload is immutable.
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
      if (!current || !profile.onboarded) throw Error('Finish setup online before using offline transactions.');
      const owner = profile.id;
      if (!owner) throw Error('Update the backend before enabling offline transactions.');
      const cached = await this.storage.read(this.key(owner));
      const [dashboard, categories] = await Promise.all([
        this.api.dashboard(session), this.api.request('categories', session)
      ]);
      const state = {owner, profile, dashboard, categories, pending:cached?.pending || [],
        savedAt:Date.now()};
      await this.storage.write(this.key(owner), state);
      await this.storage.write('active', {owner, sessionId:session.sessionId, expiresAt:current.expiresAt});
      return state;
    });
  }
  async offline() {
    return this.exclusive(async () => {
      const hint = await this.storage.read('active');
      if (!hint || Date.parse(hint.expiresAt) <= Date.now()) return null;
      const state = await this.storage.read(this.key(hint.owner));
      return state && Date.now() >= state.savedAt - 60000 ? {session:{sessionId:hint.sessionId}, state} : null;
    });
  }
  async read(owner) { return this.storage.read(this.key(owner)); }
  async enqueue(owner, payload) {
    return this.exclusive(async () => {
      const hint = await this.storage.read('active');
      if (!hint || hint.owner !== owner || Date.parse(hint.expiresAt) <= Date.now())
        throw Error('Sign in online before saving another offline entry.');
      const state = await this.read(owner);
      const existing = state.pending.find(row => row.payload.clientRequestId === payload.clientRequestId);
      if (existing) {
        if (JSON.stringify(existing.payload) !== JSON.stringify(payload)) throw Error('This entry already has saved details.');
        return state;
      }
      if (state.pending.length >= 100) throw Error('Sync your 100 pending entries before adding more.');
      const next = {...state, pending:[...state.pending, {payload:JSON.parse(JSON.stringify(payload)), status:'queued'}]};
      await this.storage.write(this.key(owner), next);
      return next;
    });
  }
  async sync(owner, session) {
    return this.exclusive(async () => {
      const identity = await this.api.request('profile', session);
      if (identity.id !== owner) throw Error('Sign in to the original account to sync these entries.');
      let state = await this.read(owner);
      for (const entry of state.pending) {
        if (entry.status === 'blocked') break;
        try {
          await this.api.record(session, entry.payload);
        } catch (error) {
          if (error.status >= 400 && error.status < 500 && error.status !== 401 && error.status !== 429) {
            state = {...state, pending:state.pending.map(row => row === entry ?
              {...row, status:'blocked', error:error.message} : row)};
            await this.storage.write(this.key(owner), state);
            return state;
          }
          throw error;
        }
        state = {...state, pending:state.pending.filter(row => row !== entry)};
        await this.storage.write(this.key(owner), state);
      }
      const [dashboard, categories] = await Promise.all([
        this.api.dashboard(session), this.api.request('categories', session)
      ]);
      state = {...state, dashboard, categories, profile:identity, savedAt:Date.now()};
      await this.storage.write(this.key(owner), state);
      return state;
    });
  }
  async resolve(owner, id, discard) {
    return this.exclusive(async () => {
      const state = await this.read(owner);
      const entry = state.pending.find(row => row.payload.clientRequestId === id);
      if (!entry || entry.status !== 'blocked') throw Error('Only a rejected entry can be retried or removed.');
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
}
module.exports = {OfflineLedger};
