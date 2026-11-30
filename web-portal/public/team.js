const status = document.querySelector('#status');
const signIn = document.querySelector('#sign-in');
const signOut = document.querySelector('#sign-out');
const festivalList = document.querySelector('#festivals');
const dateFormat = new Intl.DateTimeFormat('et', { dateStyle: 'medium', timeStyle: 'short' });
let pending;

function element(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text) node.textContent = text;
  return node;
}

function renderRevision(revision) {
  const row = element('div', 'details');
  const date = new Date(revision.driveModifiedAt ?? NaN);
  if (Number.isFinite(date.valueOf())) {
    const time = element('time', '', 'Muudetud ' + dateFormat.format(date));
    time.dateTime = date.toISOString();
    row.append(time);
  } else {
    row.append(element('span', '', 'Muutmisaeg teadmata'));
  }
  row.append(element('span', '', revision.driveModifiedBy || 'Muutja teadmata'));
  return row;
}

function renderFestival(festival) {
  const section = element('section', 'festival');
  const header = element('header', 'festival-header');
  header.append(element('h2', '', festival.name));
  section.append(header);
  if (!festival.plans.length) {
    section.append(element('p', 'empty', 'Selles festivalis pole veel plaane.'));
    return section;
  }
  const plans = element('ul', 'plans');
  for (const plan of festival.plans) {
    const item = element('li', 'plan');
    const heading = element('div', 'plan-heading');
    const open = element('a', 'open-plan', 'Ava Plaanisepas');
    open.href = 'plaanisepp://open/' + encodeURIComponent(festival.id) + '/' + encodeURIComponent(plan.id);
    open.setAttribute('aria-label', 'Ava Plaanisepas · ' + plan.name);
    heading.append(element('h3', 'plan-name', plan.name), open);
    item.append(heading);
    if (plan.status === 'conflict') {
      item.append(element('p', 'conflict', 'Versioonikonflikt · ' + plan.revisions.length + ' haru'));
    }
    item.append(...plan.revisions.map(renderRevision));
    plans.append(item);
  }
  section.append(plans);
  return section;
}

function showSignIn(message) {
  pending?.abort();
  pending = undefined;
  festivalList.replaceChildren();
  signOut.hidden = true;
  signIn.hidden = false;
  status.textContent = message;
}

async function loadFestivals({ credential }) {
  if (!credential) return;
  pending?.abort();
  const request = new AbortController();
  pending = request;
  signIn.hidden = true;
  signOut.hidden = false;
  status.textContent = 'Laadin kataloogi…';
  try {
    const response = await fetch('/v1/team/festivals', {
      headers: { Authorization: 'Bearer ' + credential },
      signal: request.signal,
    });
    if (request.signal.aborted) return;
    if (!response.ok) {
      showSignIn(response.status === 401
        ? 'Google’i sisselogimist ei õnnestunud kinnitada. Proovi uuesti.'
        : 'Kataloogi ei õnnestunud laadida. Proovi uuesti.');
      return;
    }
    const { festivals } = await response.json();
    if (request.signal.aborted) return;
    festivalList.replaceChildren(...festivals.map(renderFestival));
    status.textContent = festivals.length ? '' : 'Sellel Google’i kontol pole ühelegi festivalile ligipääsu.';
  } catch {
    if (!request.signal.aborted) showSignIn('Kataloogi ei õnnestunud laadida. Proovi uuesti.');
  } finally {
    if (pending === request) pending = undefined;
  }
}

async function initialize() {
  try {
    const response = await fetch('/v1/team/config');
    if (!response.ok) throw new Error('Configuration unavailable');
    const { clientId } = await response.json();
    if (!clientId) {
      status.textContent = 'Google’iga veebis sisselogimine pole veel seadistatud.';
      return;
    }
    await new Promise((resolve, reject) => {
      const script = document.createElement('script');
      script.src = 'https://accounts.google.com/gsi/client';
      script.onload = resolve;
      script.onerror = reject;
      document.head.append(script);
    });
    const googleSignIn = window.google.accounts.id;
    googleSignIn.initialize({ client_id: clientId, callback: loadFestivals });
    googleSignIn.renderButton(signIn, { theme: 'outline', size: 'large', locale: 'et' });
    signOut.addEventListener('click', () => {
      googleSignIn.disableAutoSelect();
      showSignIn('Logi Google’iga sisse, et näha oma festivale ja plaane.');
    });
    status.textContent = 'Logi Google’iga sisse, et näha oma festivale ja plaane.';
  } catch {
    status.textContent = 'Sisselogimist ei õnnestunud laadida. Värskenda lehte ja proovi uuesti.';
  }
}

initialize();
