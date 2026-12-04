const pick = selector => document.querySelector(selector);
const make = (tag, text, className) => {
  const element = document.createElement(tag);
  if (text !== undefined) element.textContent = text;
  if (className) element.className = className;
  return element;
};

function feedback(id, text = '', isError = false) {
  const element = pick('#' + id);
  element.textContent = text;
  element.hidden = !text;
  element.classList.toggle('error', isError);
}

function button(text, handler, className = 'quiet') {
  const element = make('button', text, 'button ' + className);
  element.type = 'button';
  element.addEventListener('click', handler);
  return element;
}

function readSession() {
  try {
    const saved = JSON.parse(sessionStorage.getItem('shortlink-session'));
    if (saved?.token && saved.expiresAt > Date.now()) return saved;
  } catch {
    // Storage may be unavailable.
  }
  return null;
}

let session = readSession();
let page = 0;
let listVersion = 0;
let analyticsVersion = 0;
let selectedLink;
let analyticsLink;
let authState;
let resendTimer;

function setSession(value) {
  session = value;
  listVersion++;
  analyticsVersion++;
  try {
    if (value) sessionStorage.setItem('shortlink-session', JSON.stringify(value));
    else sessionStorage.removeItem('shortlink-session');
  } catch {
    // Keep the session in memory if storage is unavailable.
  }
  pick('#sign-in').hidden = Boolean(value);
  pick('#sign-up').hidden = Boolean(value);
  pick('#sign-out').hidden = !value;
  pick('#account-email').textContent = value?.email || '';
}

function showHome() {
  listVersion++;
  pick('#dashboard').hidden = true;
  pick('#link-list').replaceChildren();
  pick('#shortener').hidden = false;
}

function endSession() {
  setSession(null);
  for (const id of ['#edit-dialog', '#analytics-dialog']) {
    if (pick(id).open) pick(id).close();
  }
  showHome();
}

async function api(path, { method = 'GET', body, useSession = false } = {}) {
  const account = useSession ? session : null;
  if (account && account.expiresAt <= Date.now()) {
    endSession();
    throw new Error('Your session expired. Sign in again.');
  }
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (account) headers.Authorization = 'Bearer ' + account.token;

  let response;
  try {
    response = await fetch(path, {
      method, headers, body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new Error('The frontend could not reach the server. Try again.');
  }
  if (response.status === 204) return null;
  const result = await response.json().catch(() => null);
  if (response.status === 401 && account && account === session) {
    endSession();
    throw new Error('Your session expired. Sign in again.');
  }
  if (!response.ok) {
    throw new Error(result?.message || result?.detail || 'Request failed (' + response.status + ').');
  }
  if (!result) throw new Error('The backend returned an empty response.');
  return result;
}

function publicUrl(value) {
  const url = new URL(value);
  if (!['http:', 'https:'].includes(url.protocol)) throw new Error('The short link is invalid.');
  return url.href;
}

async function copy(value, feedbackId) {
  try {
    await navigator.clipboard.writeText(value);
    feedback(feedbackId, 'Link copied.');
  } catch {
    feedback(feedbackId, 'Copy failed. Select the displayed link and copy it manually.', true);
  }
}

async function whileBusy(form, action) {
  const submit = form.querySelector('[type=submit]');
  if (submit.disabled) return;
  submit.disabled = true;
  try {
    await action();
  } finally {
    submit.disabled = false;
  }
}

const createForm = pick('#create-link');
createForm.addEventListener('submit', event => {
  event.preventDefault();
  whileBusy(createForm, async () => {
    feedback('create-feedback', 'Creating link…');
    pick('#create-result').hidden = true;
    const fields = new FormData(createForm);
    try {
      const body = { originalUrl: publicUrl(fields.get('originalUrl').trim()) };
      for (const key of ['title', 'customAlias']) {
        if (fields.get(key).trim()) body[key] = fields.get(key).trim();
      }
      if (fields.get('expiresAt')) body.expiresAt = new Date(fields.get('expiresAt')).toISOString();
      const link = await api('/api/v1/links', { method: 'POST', body, useSession: true });
      const anchor = pick('#new-link');
      anchor.href = publicUrl(link.shortUrl);
      anchor.textContent = anchor.href;
      pick('#create-result').hidden = false;
      feedback('create-feedback');
    } catch (error) {
      feedback('create-feedback', error.message, true);
    }
  });
});
pick('#copy-link').addEventListener('click', () => copy(pick('#new-link').href, 'create-feedback'));

const authDialog = pick('#auth-dialog');
const authForm = pick('#auth-form');
const emailField = authForm.elements.email;
const codeField = authForm.elements.code;

function authStep(email) {
  authState.email = email;
  emailField.readOnly = Boolean(email);
  pick('#code-field').hidden = !email;
  codeField.required = Boolean(email);
  codeField.value = '';
  pick('#change-email').hidden = !email;
  pick('#resend').hidden = !email;
  authForm.querySelector('[type=submit]').textContent = email ? 'Verify code' : 'Send code';
  (email ? codeField : emailField).focus();
}

function openAuth(purpose) {
  authState = { purpose, email: null, resendAt: 0 };
  authForm.reset();
  pick('#auth-title').textContent = purpose === 'signup' ? 'Create account' : 'Sign in';
  feedback('auth-feedback');
  authDialog.showModal();
  authStep(null);
}

function updateResend() {
  clearTimeout(resendTimer);
  if (!authDialog.open || !authState.email) return;
  const seconds = Math.max(0, Math.ceil((authState.resendAt - Date.now()) / 1000));
  const resend = pick('#resend');
  resend.disabled = seconds > 0;
  resend.textContent = seconds ? 'Resend in ' + seconds + 's' : 'Resend code';
  if (seconds) resendTimer = setTimeout(updateResend, 1000);
}

async function sendCode(state, email) {
  const result = await api('/api/auth/otp/request', {
    method: 'POST', body: { email, purpose: state.purpose },
  });
  if (authState !== state || !authDialog.open) return;
  authStep(email);
  state.resendAt = Date.now() + (result.resendAfterSeconds ?? 60) * 1000;
  updateResend();
  feedback('auth-feedback', result.message || 'Check your email for a verification code.');
}

authForm.addEventListener('submit', event => {
  event.preventDefault();
  whileBusy(authForm, async () => {
    const state = authState;
    try {
      if (!state.email) {
        feedback('auth-feedback', 'Requesting code…');
        await sendCode(state, emailField.value.trim());
        return;
      }
      feedback('auth-feedback', 'Verifying code…');
      const verified = await api('/api/auth/otp/verify', {
        method: 'POST',
        body: { email: state.email, purpose: state.purpose, code: codeField.value },
      });
      if (!verified.verificationToken) throw new Error('Verification token was missing.');
      if (authState !== state || !authDialog.open) return;
      const account = await api('/api/auth/' + state.purpose, {
        method: 'POST', body: { verificationToken: verified.verificationToken },
      });
      if (!account.accessToken) throw new Error('Access token was missing.');
      if (authState !== state || !authDialog.open) return;
      setSession({
        token: account.accessToken,
        email: account.email || state.email,
        expiresAt: Date.now() + (account.expiresInSeconds ?? 1800) * 1000,
      });
      authDialog.close();
      showDashboard();
    } catch (error) {
      if (authState === state && authDialog.open) feedback('auth-feedback', error.message, true);
    }
  });
});

pick('#change-email').addEventListener('click', () => {
  authState = { purpose: authState.purpose, email: null, resendAt: 0 };
  authStep(null);
  updateResend();
  feedback('auth-feedback');
});
pick('#resend').addEventListener('click', async event => {
  const state = authState;
  const resend = event.currentTarget;
  resend.disabled = true;
  try {
    await sendCode(state, state.email);
  } catch (error) {
    if (authState === state && authDialog.open) {
      feedback('auth-feedback', error.message, true);
      updateResend();
    }
  }
});
authDialog.addEventListener('close', () => clearTimeout(resendTimer));

function showDashboard() {
  if (!session) return openAuth('signin');
  pick('#shortener').hidden = true;
  pick('#dashboard').hidden = false;
  pick('#dashboard-heading').focus();
  loadLinks(0);
}

async function loadLinks(targetPage) {
  const version = ++listVersion;
  const list = pick('#link-list');
  list.replaceChildren();
  pick('#pagination').hidden = true;
  feedback('dashboard-feedback', 'Loading links…');
  try {
    const result = await api('/api/v1/links?page=' + targetPage + '&size=8', { useSession: true });
    if (version !== listVersion) return;
    if (targetPage > 0 && !result.content.length) return loadLinks(targetPage - 1);
    page = result.page;
    for (const link of result.content) list.append(renderLink(link));
    feedback('dashboard-feedback', result.content.length ? '' : 'No links yet. Create a link while signed in to see it here.');
    pick('#pagination').hidden = result.totalPages < 2;
    pick('#page-label').textContent = 'Page ' + (page + 1) + ' of ' + result.totalPages;
    pick('#prev-page').disabled = page === 0;
    pick('#next-page').disabled = page + 1 >= result.totalPages;
  } catch (error) {
    if (version === listVersion) feedback('dashboard-feedback', error.message, true);
    else if (!session) feedback('create-feedback', error.message, true);
  }
}

function renderLink(link) {
  const row = make('article', undefined, 'link-row');
  const detail = make('div');
  const status = !link.active ? 'Disabled' :
    link.expiresAt && Date.parse(link.expiresAt) <= Date.now() ? 'Expired' : 'Active';
  const anchor = make('a');
  anchor.href = publicUrl(link.shortUrl);
  anchor.textContent = anchor.href;
  anchor.target = '_blank';
  anchor.rel = 'noopener noreferrer';
  detail.append(make('h2', link.title || link.shortCode), anchor,
    make('p', link.originalUrl), make('span', status, 'status'));
  const actions = make('div', undefined, 'link-actions');
  actions.append(
    button('Copy', () => copy(anchor.href, 'dashboard-feedback')),
    button('Analytics', () => openAnalytics(link)),
    button('Edit', () => openEdit(link)),
    button('Delete', () => deleteLink(link), 'quiet danger'),
  );
  row.append(detail, actions);
  return row;
}

async function deleteLink(link) {
  if (!window.confirm('Permanently delete the short link ' + link.shortCode + '?')) return;
  try {
    await api('/api/v1/links/' + link.id, { method: 'DELETE', useSession: true });
    await loadLinks(page);
  } catch (error) {
    feedback(session ? 'dashboard-feedback' : 'create-feedback', error.message, true);
  }
}

const editForm = pick('#edit-form');
function localInputValue(iso) {
  if (!iso) return '';
  const date = new Date(iso);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}
function openEdit(link) {
  selectedLink = link;
  editForm.elements.title.value = link.title || '';
  editForm.elements.expiresAt.value = localInputValue(link.expiresAt);
  editForm.elements.active.checked = link.active;
  feedback('edit-feedback');
  pick('#edit-dialog').showModal();
}

editForm.addEventListener('submit', event => {
  event.preventDefault();
  whileBusy(editForm, async () => {
    const link = selectedLink;
    const fields = editForm.elements;
    const body = {};
    if (fields.title.value.trim() !== (link.title || '')) body.title = fields.title.value.trim() || null;
    if (fields.active.checked !== link.active) body.active = fields.active.checked;
    if (fields.expiresAt.value !== localInputValue(link.expiresAt)) {
      body.expiresAt = fields.expiresAt.value ? new Date(fields.expiresAt.value).toISOString() : null;
    }
    if (!Object.keys(body).length) {
      feedback('edit-feedback', 'No changes to save.');
      return;
    }
    try {
      await api('/api/v1/links/' + link.id, { method: 'PATCH', body, useSession: true });
      if (selectedLink === link) pick('#edit-dialog').close();
      if (session && !pick('#dashboard').hidden) await loadLinks(page);
    } catch (error) {
      feedback(session ? 'edit-feedback' : 'create-feedback', error.message, true);
    }
  });
});

const analyticsDialog = pick('#analytics-dialog');
function openAnalytics(link) {
  analyticsLink = link;
  analyticsDialog.showModal();
  loadAnalytics();
}

async function loadAnalytics() {
  const version = ++analyticsVersion;
  const content = pick('#analytics-content');
  content.replaceChildren();
  feedback('analytics-feedback', 'Loading analytics…');
  try {
    const days = pick('#analytics-days').value;
    const result = await api('/api/v1/links/' + analyticsLink.id + '/analytics?days=' + days,
      { useSession: true });
    if (version !== analyticsVersion || !analyticsDialog.open) return;
    feedback('analytics-feedback');
    content.append(make('p', result.totalClicks.toLocaleString() + ' total clicks', 'analytics-total'),
      make('p', result.from + ' to ' + result.through + ' (UTC)'));
    const max = Math.max(1, ...result.daily.map(day => day.clicks));
    for (const day of result.daily) {
      const plot = make('div', undefined, 'daily');
      const bar = make('progress');
      bar.max = max;
      bar.value = day.clicks;
      bar.setAttribute('aria-label', day.date + ': ' + day.clicks + ' clicks');
      plot.append(make('span', day.date), bar, make('span', day.clicks.toLocaleString()));
      content.append(plot);
    }
  } catch (error) {
    if (!session) feedback('create-feedback', error.message, true);
    else if (version === analyticsVersion) feedback('analytics-feedback', error.message, true);
  }
}

pick('#analytics-days').addEventListener('change', loadAnalytics);
for (const close of document.querySelectorAll('[data-close]')) {
  close.addEventListener('click', () => close.closest('dialog').close());
}
pick('#home').addEventListener('click', showHome);
pick('#new-link-button').addEventListener('click', () => {
  showHome();
  pick('#original-url').focus();
});
pick('#show-dashboard').addEventListener('click', showDashboard);
pick('#sign-in').addEventListener('click', () => openAuth('signin'));
pick('#sign-up').addEventListener('click', () => openAuth('signup'));
pick('#sign-out').addEventListener('click', endSession);
pick('#prev-page').addEventListener('click', () => loadLinks(page - 1));
pick('#next-page').addEventListener('click', () => loadLinks(page + 1));
setSession(session);
