'use strict';

let accessToken = null;
let currentCase = null;

const $ = (id) => document.getElementById(id);

function correlationId() {
    return 'page-' + crypto.randomUUID().slice(0, 8);
}

async function api(method, path, body) {
    const headers = { 'X-Correlation-Id': correlationId() };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (accessToken) headers['Authorization'] = 'Bearer ' + accessToken;
    const response = await fetch(path, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body)
    });
    let json = null;
    try { json = await response.json(); } catch (e) { json = null; }
    return { status: response.status, json };
}

function show(label, result, extra) {
    const box = $('result');
    const kind = result.status < 300 ? 'ok' : result.status < 500 ? 'client' : 'bad';
    box.className = 'result ' + kind;
    const lines = [];
    const j = result.json || {};
    if (result.status >= 400) {
        lines.push(`code:          ${j.code ?? '-'}`);
        lines.push(`message:       ${j.message ?? '-'}`);
        lines.push(`correlationId: ${j.correlationId ?? '-'}`);
    } else if (j.status) {
        lines.push(`case ${j.businessKey}  status: ${j.status}`);
    }
    if (extra) lines.push(extra);
    box.innerHTML = `<span class="code">HTTP ${result.status}</span>  ${escapeHtml(label)}\n`
        + lines.map(escapeHtml).join('\n');
}

function escapeHtml(text) {
    return text.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
}

function showCase(view) {
    currentCase = view;
    $('caseBox').classList.remove('hidden');
    $('caseKey').textContent = view.businessKey;
    $('caseTitle').textContent = view.title;
    $('caseStatus').textContent = view.status;
    $('caseStatus').dataset.status = view.status;
    document.querySelectorAll('.caseList button').forEach((b) =>
        b.classList.toggle('selected', b.dataset.id === view.id));
}

function caseItem(view) {
    const item = document.createElement('li');
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'caseItem';
    button.dataset.id = view.id;
    const key = document.createElement('strong');
    key.textContent = view.businessKey;
    const title = document.createElement('span');
    title.textContent = view.title;
    button.append(key, title);
    button.addEventListener('click', () => showCase(view));
    item.append(button);
    return item;
}

async function loadCases() {
    const result = await api('GET', '/api/v1/bank-cases');
    if (result.status !== 200) {
        show('list cases', result);
        return;
    }
    for (const status of ['New', 'InProgress', 'Resolved']) {
        const rows = result.json.filter((c) => c.status === status);
        const list = $('list' + status);
        list.replaceChildren(...rows.map(caseItem));
        if (rows.length === 0) {
            const empty = document.createElement('li');
            empty.className = 'none';
            empty.textContent = 'No cases';
            list.append(empty);
        }
        $('count' + status).textContent = rows.length;
    }
    if (currentCase) {
        const fresh = result.json.find((c) => c.id === currentCase.id);
        if (fresh) showCase(fresh);
    }
}

function signedIn(me, expiresIn) {
    const role = (me.authorities[0] || '').replace('ROLE_', '');
    $('meName').textContent = me.username;
    $('meRole').textContent = role;
    $('meExpires').textContent = Math.round(expiresIn / 60);
    $('whoName').textContent = me.username;
    $('whoRole').textContent = role;
    $('who').classList.remove('hidden');
    $('loginCard').classList.add('hidden');
    $('workCard').classList.remove('hidden');
    $('listCard').classList.remove('hidden');
    loadCases();
}

function signedOut() {
    accessToken = null;
    $('who').classList.add('hidden');
    $('workCard').classList.add('hidden');
    $('listCard').classList.add('hidden');
    $('caseBox').classList.add('hidden');
    currentCase = null;
    $('loginCard').classList.remove('hidden');
    $('password').value = '';
}

$('loginForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    const login = await api('POST', '/api/v1/auth/login', {
        username: $('username').value,
        password: $('password').value
    });
    $('password').value = '';
    if (login.status !== 200) {
        accessToken = null;
        show('sign in failed', login);
        return;
    }
    accessToken = login.json.accessToken;
    const me = await api('GET', '/api/me');
    if (me.status !== 200) {
        accessToken = null;
        show('who am I', me);
        return;
    }
    signedIn(me.json, login.json.expiresIn);
    show('signed in as ' + me.json.username, me);
});

$('logout').addEventListener('click', () => {
    signedOut();
    $('result').className = 'result empty';
    $('result').textContent = 'Signed out. The token was dropped.';
});

$('anonCall').addEventListener('click', async () => {
    const path = currentCase ? '/api/v1/bank-cases/' + currentCase.id : '/api/v1/bank-cases/00000000-0000-0000-0000-000000000001';
    const result = await api('GET', path);
    show('GET case with no token', result);
});

$('createForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    const result = await api('POST', '/api/v1/bank-cases', {
        businessKey: $('businessKey').value,
        title: $('title').value
    });
    if (result.status === 201) {
        showCase(result.json);
        loadCases();
    }
    show('open case', result);
});

$('refreshList').addEventListener('click', loadCases);

$('readCase').addEventListener('click', async () => {
    const result = await api('GET', '/api/v1/bank-cases/' + currentCase.id);
    if (result.status === 200) showCase(result.json);
    show('read case', result);
});

$('takeCase').addEventListener('click', async () => {
    const result = await api('POST', '/api/v1/bank-cases/' + currentCase.id + '/take');
    if (result.status === 200) showCase(result.json);
    show('take into work', result);
    loadCases();
});

$('resolveCase').addEventListener('click', async () => {
    const result = await api('POST', '/api/v1/bank-cases/' + currentCase.id + '/resolve');
    if (result.status === 200) {
        showCase(result.json);
        show('resolve', result);
        loadCases();
        return;
    }
    const after = await api('GET', '/api/v1/bank-cases/' + currentCase.id);
    if (after.status === 200) showCase(after.json);
    show('resolve', result, after.status === 200 ? `case status in the table is still: ${after.json.status}` : undefined);
});
