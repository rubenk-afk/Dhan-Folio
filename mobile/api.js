// Access tokens remain in memory. Refresh credentials use the platform vault.
const base = (process.env.EXPO_PUBLIC_API_URL || 'http://127.0.0.1:8092').replace(/\/+$/, '');

class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

const persistent=['4','5','6','7','8','9','10','11'].includes(process.env.EXPO_PUBLIC_LESSON);
const vault=persistent?require('./vault'):null;
async function raw(path, token, data, method) {
  const controller = new AbortController();
  const provider = path.includes('/supabase/');
  const timer = setTimeout(() => controller.abort(), path.startsWith('privacy/')?60000:provider ? 25000 : 10000);
  try {
    const headers = {Accept: 'application/json'};
    if (persistent) headers['X-Folio-Client']=vault.client;
    if (token) headers.Authorization = 'Bearer ' + token;
    if (data) headers['Content-Type'] = 'application/json';
    const response = await fetch(base + '/api/' + path, {
      credentials:persistent?'include':'omit', method: method || (data ? 'POST' : 'GET'), headers, signal: controller.signal,
      body: data ? JSON.stringify(data) : undefined
    });
    if (!response.ok) {
      const messages = {
        400: 'Check the details and try again.',
        401: path === 'auth/login' ? 'Check your email and password.' : 'Session expired. Sign in again.',
        404: 'Account unavailable. Refresh your balances.',
        409: 'The balance or account changed. Refresh and review before trying again.',
        410: 'This trash entry has passed its 30-day restore window.'
      };
      if (provider) {
        Object.assign(messages, {
          400: 'Check the email, code and password requirements.',
          401: path === 'auth/supabase/login' ? 'Check the email and password. Confirm the email first.' :
            'The code is invalid or expired. Use the latest email or request a new code.',
          409: 'Account already in use. Sign in with your original PennyPilot login to link this email.',
          429: 'Too many attempts. Please wait before trying again.',
          503: 'Supabase Auth is unavailable. Check the lesson server or provider settings.'
        });
      }
      if(path.startsWith('security/')) Object.assign(messages,{
        403: 'Verification failed, expired, or is temporarily blocked. Check your code and try again later.',
        503: 'Authenticator setup is unavailable. Restart the local lesson server and try again.'
      });
      if(path==='auth/mfa') messages[403]='Authenticator code or recovery code is invalid, expired, or temporarily blocked.';
      if(path==='privacy/export') messages[403]='Verify your password or authenticator code in Profile before downloading your data.';
      if(path.startsWith('privacy/backup')) Object.assign(messages,{
        400:'The backup or passphrase is invalid. Check the file and try again.',
        403:'Verify your password or authenticator code in Profile first.',
        409:'Restore cannot proceed. Check the backup email, preview, and that this ledger is still empty.',
        413:'This backup is too large for the local preview.'
      });
      if(path.startsWith('privacy/deletion')) Object.assign(messages,{
        400:'Type the deletion confirmation exactly.',
        403:'Verify your password or authenticator code before continuing.',
        409:'The account changed after the impact preview. Review deletion again.'
      });
      if(path.startsWith('statements/')) Object.assign(messages,{
        400:'Check the statement rows, selected type and category, then review again.',
        404:'The account or category is unavailable. Refresh and review again.',
        409:'A selected row now matches ledger history, duplicates an import, or exceeds the balance. Compare again.'
      });
      if(path==='transactions' && data?.nativeAmount) Object.assign(messages,{
        400:'Check the native amount, manual rate, ledger amount and rate date. Native amount × rate must equal the ledger amount rounded to two decimals.',
        409:'The foreign account or entry changed. Refresh balances and review before retrying.'
      });
      throw new ApiError(response.status, messages[response.status] || 'The server could not complete this request.');
    }
    return response.status === 204 ? null : await response.json();
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new ApiError(0, 'Cannot reach PennyPilot. Check that the lesson server is running.');
  } finally {
    clearTimeout(timer);
  }
}

async function accept(session) {
  if(session.refreshToken) await vault.save(session.refreshToken);
  delete session.refreshToken;
  return session;
}
let renewal;
async function restore(session) {
  const exchange=async()=>{
    const refreshToken=await vault.read();
    if(vault.client!=='web' && !refreshToken) return null;
    return accept(await raw('auth/refresh',null,{refreshToken,sessionId:session?.sessionId}));
  };
  const locks=globalThis.navigator?.locks;
  if(!renewal) renewal=(locks && vault.client==='web'?locks.request('folio-refresh',exchange):exchange()).finally(()=>{renewal=null;});
  const next=await renewal;
  if(session && (!next || next.sessionId!==session.sessionId)) throw new ApiError(401,'Sign in again.');
  return next;
}
async function request(path,token,data,method) {
  if(!token?.sessionId) return raw(path,token,data,method);
  try {return await raw(path,token.accessToken,data,method);}
  catch(e){
    if(e.status!==401) throw e;
    Object.assign(token,await restore(token));
    return raw(path,token.accessToken,data,method);
  }
}
async function forget(token) {
  await raw('auth/logout',token.accessToken,{}).catch(e=>{if(e.status!==401) throw e;});
  await raw('auth/forget',null,{refreshToken:await vault.read()});
  await vault.save(null);
}
const login = (email, password) => request('auth/login', null, {email:email.trim(), password});
const logout = token => request('auth/logout', token, {});
const dashboard = token => request('dashboard', token);
const createAccount = (token, data) => request('accounts', token, data);
const record = (token, data) => request('transactions', token, data);

const signup = (name,email,password) => request('auth/supabase/signup',null,{name:name.trim(),email:email.trim(),password});
const signIn = (email,password) => request('auth/supabase/login',null,{email:email.trim(),password});
const sendOtp = email => request('auth/supabase/otp',null,{email:email.trim()});
const resend = email => request('auth/supabase/resend',null,{email:email.trim()});
const verify = (email,code) => request('auth/supabase/verify',null,{email:email.trim(),code});
const completeMfa = (mfaToken,code) => request('auth/mfa',null,{mfaToken,code:code.trim()});
const startLink = token => request('profile/supabase/start',token,{});
const link = (token,code) => request('profile/supabase/link',token,{code});

module.exports = {request,restore,accept,forget,login, logout, dashboard, createAccount, record, signup, signIn, sendOtp, resend, verify, completeMfa, startLink, link};
