const input = document.querySelector('#find');
const results = document.querySelector('#results');
const reading = document.querySelector('#reading');
const hits = document.querySelector('#hits');
const contents = document.querySelector('#contents');
const compact = matchMedia('(max-width: 800px)');
const sections = [...document.querySelectorAll('.chapter')];
const chapterLinks = [...contents.querySelectorAll('.nav-group a')];
const mobileChapter = document.querySelector('#mobile-chapter');
const entries = [];
const chinese = document.documentElement.lang === 'zh-CN';
const languageLink = document.querySelector('.language-link');
const alternatePage = languageLink.getAttribute('href');
const home = document.querySelector('.atlas-home');
const articleNav = document.querySelector('.article-nav');

const outline = document.querySelector('.outline');
const pager = document.querySelector('.pager');
const theme = document.querySelector('.theme');
const root = document.documentElement;
const systemTheme = matchMedia('(prefers-color-scheme: dark)');

function updateTheme() {
  const dark = root.dataset.theme ? root.dataset.theme === 'dark' : systemTheme.matches;
  theme.setAttribute('aria-pressed', String(dark));
  theme.title = dark ? (chinese ? '切换浅色' : 'Use light theme') : (chinese ? '切换深色' : 'Use dark theme');
  theme.setAttribute('aria-label', chinese ? '深色模式' : 'Dark mode');
}
theme.hidden = false;
updateTheme();
systemTheme.addEventListener('change', updateTheme);
theme.addEventListener('click', () => {
  root.dataset.theme = theme.getAttribute('aria-pressed') === 'true' ? 'light' : 'dark';
  try { localStorage.setItem('xot.wiki.theme', root.dataset.theme); } catch {}
  updateTheme();
});

function updateNavigation(chapter) {
  pager.hidden = !chapter;
  outline.open = false;
  if (!chapter) return;
  const position = sections.indexOf(chapter);
  const links = [...chapter.querySelectorAll('h3[id], .help dt[id]')].map(heading => {
    const link = document.createElement('a');
    link.href = '#' + heading.id;
    link.textContent = (heading.querySelector('.group-name') || heading).textContent;
    return link;
  });
  outline.hidden = links.length < 2;
  outline.querySelector('div').replaceChildren(...links);
  for (const [index, button] of [...pager.children].entries()) {
    const neighbor = sections[position + (index === 0 ? -1 : 1)];
    button.hidden = !neighbor;
    if (!neighbor) continue;
    button.href = '#' + neighbor.id;
    button.querySelector('span').textContent = neighbor.querySelector('h2').textContent;
  }
}

function addEntry(node, label, description, section) {
  const entry = { id: node.id, label, description, section };
  entry.key = (label + ' ' + section + ' ' + description).toLowerCase();
  if (node.closest('.parameter-group')?.querySelector('h3')?.id.startsWith('ws-')) {
    entry.key += ' workshop 工坊';
  }
  entries.push(entry);
}

for (const chapter of sections) {
  const title = chapter.querySelector('h2').textContent;
  addEntry(chapter, title, chapter.querySelector('.intro').textContent, '');
  for (const heading of chapter.querySelectorAll('h3[id], h4[id]')) {
    addEntry(heading, (heading.querySelector('.group-name') || heading).textContent, heading.querySelector('code')?.textContent || '', title);
  }
  for (const row of chapter.querySelectorAll('tr[id]')) {
    const label = [...row.querySelectorAll('th code')].map(code => code.textContent).join(' / ');
    const values = [...row.cells[1].childNodes].map(node => node.textContent).join(' ');
    const group = row.closest('.parameter-group')?.querySelector('h3');
    addEntry(row, label, values + ' · ' + row.cells[2].textContent, group ? title + ' › ' + (group.querySelector('.group-name') || group).textContent : title);
  }
  for (const term of chapter.querySelectorAll('dt[id]')) {
    addEntry(term, term.textContent, term.nextElementSibling.textContent, title);
  }
}

let previousScroll = 0;
function showResults() {
  const words = input.value.trim().toLowerCase().split(/\s+/).filter(Boolean);
  if (!reading.hidden && words.length) previousScroll = window.scrollY;
  const returning = reading.hidden && !words.length;
  reading.hidden = words.length > 0;
  results.hidden = !reading.hidden;
  document.body.classList.toggle('is-searching', !results.hidden);
  hits.replaceChildren();
  if (returning) window.scrollTo(0, previousScroll);
  if (results.hidden) return;
  const matches = entries.filter(entry => words.every(word => entry.key.includes(word)));
  const query = words.join(' ');
  function relevance(entry) {
    const label = entry.label.toLowerCase();
    if (label === query) return 3;
    if (label.startsWith(query)) return 2;
    return Number(label.includes(words[0]));
  }
  matches.sort((a, b) => relevance(b) - relevance(a) || Number(!b.section) - Number(!a.section));
  document.querySelector('#count').textContent = matches.length
    ? matches.length + (chinese ? ' 个结果' : matches.length === 1 ? ' match' : ' matches')
    : chinese ? '没有找到结果。试试 JSON 字段名或更短的关键词。' : 'No matches. Try a JSON field name or a shorter keyword.';
  for (const entry of matches) {
    const li = document.createElement('li');
    const link = document.createElement('a');
    link.href = '#' + entry.id;
    link.textContent = entry.label;
    const p = document.createElement('p');
    if (entry.section) {
      const section = document.createElement('small');
      section.textContent = entry.section;
      li.append(section);
    }
    li.append(link);
    if (entry.description) {
      p.textContent = entry.description;
      li.append(p);
    }
    hits.append(li);
  }
}

function clearSearch() {
  input.value = '';
  showResults();
}

function expandGroup(group, open) {
  group.classList.toggle('collapsed', !open);
  group.querySelector('.group-toggle').setAttribute('aria-expanded', String(open));
  group.querySelector('.group-content').hidden = !open;
}

for (const group of document.querySelectorAll('.parameter-group')) {
  const heading = group.querySelector('h3');
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'group-toggle';
  button.append(...heading.childNodes);
  const panel = document.createElement('div');
  panel.className = 'group-content';
  panel.id = heading.id + '-panel';
  while (heading.nextSibling) panel.append(heading.nextSibling);
  group.append(panel);
  button.setAttribute('aria-controls', panel.id);
  heading.replaceChildren(button);
  group.classList.add('enhanced');
  const chapter = group.closest('.chapter');
  expandGroup(group, group === chapter.querySelector('.parameter-group'));
  button.addEventListener('click', () => expandGroup(group, group.classList.contains('collapsed')));
}

function showLocation(focus = false) {
  const target = document.getElementById(location.hash.slice(1));
  const chapter = target?.closest('.chapter');
  for (const section of sections) section.hidden = section !== chapter;
  home.hidden = Boolean(chapter);
  document.body.classList.toggle('is-home', !chapter);
  articleNav.hidden = !chapter;
  updateNavigation(chapter);
  const currentLink = chapterLinks.find(link => link.hash === '#' + chapter?.id);
  chapterLinks.forEach(link => {
    if (link === currentLink) link.setAttribute('aria-current', 'page');
    else link.removeAttribute('aria-current');
  });
  articleNav.querySelector('.article-category').textContent = currentLink?.closest('.nav-group').querySelector('p').textContent || '';
  mobileChapter.textContent = currentLink?.textContent || '';
  languageLink.href = alternatePage + (chapter ? location.hash : '');
  if (compact.matches) contents.open = false;
  const group = target?.closest('.parameter-group');
  if (group) expandGroup(group, true);
  if (chapter && target !== chapter) {
    if (group && target.matches('tr')) {
      const distance = target.getBoundingClientRect().top - group.getBoundingClientRect().top;
      const context = distance < innerHeight * 0.4 ? Math.ceil(distance) : 0;
      target.style.scrollMarginTop = 'calc(var(--anchor) + ' + context + 'px)';
    }
    target.scrollIntoView({block: 'start'});
  } else {
    window.scrollTo(0, 0);
  }
  if (focus) {
    const destination = !chapter ? document.querySelector('#guide')
      : target === chapter ? chapter.querySelector('h2') : target;
    destination.setAttribute('tabindex', '-1');
    destination.focus({preventScroll: true});
  }
}

for (const sample of document.querySelectorAll('figure.sample')) {
  const code = sample.querySelector('pre code');
  const json = code.textContent;
  const tokens = /"(?:\\.|[^"\\])*"|-?\b\d+(?:\.\d+)?|\b(?:true|false|null)\b/g;
  const highlighted = document.createDocumentFragment();
  let end = 0;
  for (const match of json.matchAll(tokens)) {
    highlighted.append(json.slice(end, match.index));
    const token = document.createElement('span');
    const [value] = match;
    end = match.index + value.length;
    const isKey = json.slice(end).trimStart().startsWith(':');
    token.className = isKey ? 'token-key' : value.startsWith('"') ? 'token-string' : 'token-value';
    token.textContent = value;
    highlighted.append(token);
  }
  highlighted.append(json.slice(end));
  code.replaceChildren(highlighted);

  const copy = document.createElement('button');
  copy.type = 'button';
  copy.className = 'copy';
  copy.textContent = chinese ? '复制 JSON' : 'Copy JSON';
  copy.setAttribute('aria-live', 'polite');
  let resetLabel;
  copy.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText(code.textContent);
      copy.textContent = chinese ? '已复制 ✓' : 'Copied ✓';
    } catch {
      const range = document.createRange();
      range.selectNodeContents(code);
      const selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
      copy.textContent = chinese ? '已选中 JSON' : 'JSON selected';
    }
    clearTimeout(resetLabel);
    resetLabel = setTimeout(() => { copy.textContent = chinese ? '复制 JSON' : 'Copy JSON'; }, 2200);
  });
  sample.querySelector('figcaption').append(copy);
}

const demo = document.querySelector('.radius-demo');
const slider = demo.querySelector('input');
const innerRadii = [...document.querySelectorAll('.recipe .token-value')].filter(node => node.textContent === '0.32');
function updateStar() {
  const value = slider.valueAsNumber;
  demo.querySelector('output').textContent = value.toFixed(2);
  const points = [];
  for (let i = 0; i < 10; i++) {
    const radius = i % 2 ? value * 50 : 50;
    const angle = i * Math.PI / 5;
    points.push([radius * Math.sin(angle), -radius * Math.cos(angle)]);
  }
  demo.querySelector('polygon').setAttribute('points', points.join(' '));
  for (const token of innerRadii) token.textContent = String(value);
}
slider.addEventListener('input', updateStar);
demo.querySelector('button').addEventListener('click', () => {
  slider.value = slider.defaultValue;
  updateStar();
});
updateStar();
demo.hidden = false;

document.querySelector('.search').hidden = false;
contents.open = !compact.matches;
compact.addEventListener('change', () => { contents.open = !compact.matches; });
input.addEventListener('input', () => {
  showResults();
  if (input.value.trim()) {
    if (compact.matches) contents.open = false;
    document.documentElement.scrollTop = 0;
  }
});
input.addEventListener('keydown', event => {
  if (event.key === 'Escape') {
    event.preventDefault();
    clearSearch();
    input.blur();
  } else if (event.key === 'Enter' && !event.isComposing) {
    event.preventDefault();
    hits.querySelector('a')?.click();
  }
});
document.querySelector('#clear').addEventListener('click', () => {
  clearSearch();
  input.focus();
});
document.addEventListener('click', event => {
  if (!outline.contains(event.target) || event.target.closest('a')) outline.open = false;
  const link = event.target.closest('a[href^="#"]');
  if (!link) return;
  if (!results.hidden) clearSearch();
  if (compact.matches) contents.open = false;
  if (link.hash === location.hash) showLocation(true);
});
document.addEventListener('keydown', event => {
  if (event.key === 'Escape') {
    if (outline.open) {
      outline.open = false;
      outline.querySelector('summary').focus();
    }
    if (compact.matches && contents.open) {
      contents.open = false;
      contents.querySelector('summary').focus();
    }
  }
  if (event.key === '/' && !event.altKey && !event.ctrlKey && !event.metaKey
      && !event.target.closest('input, textarea, select, [contenteditable="true"]')) {
    event.preventDefault();
    input.focus();
    input.select();
  }
});
window.addEventListener('hashchange', () => { clearSearch(); showLocation(true); });
showLocation();
