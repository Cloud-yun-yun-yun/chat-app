import * as fs from 'fs';
import * as path from 'path';

const root = 'D:/Output/JavaCode/chat-app';

const excludedDirs = new Set(['node_modules', 'dist', 'target', '.git', '.mvn', 'maven-status', 'classes', 'surefire-reports', 'build']);
const scaffoldFiles = new Set(['manifest.json', 'pages.json', 'uni.scss', 'shime-uni.d.ts']);

// Strip comments (block, line, html) while preserving string literals
function stripComments(code, lang) {
  let out = '';
  let i = 0, n = code.length;
  let state = 'code', quote = '';
  while (i < n) {
    const c = code[i];
    const d = code[i + 1];
    if (state === 'code') {
      if (lang !== 'json' && c === '<' && code.substr(i, 4) === '<!--') {
        state = 'htmlComment'; i += 4; out += ' '; continue;
      }
      if (c === '/' && d === '/') { state = 'line'; i += 2; out += ' '; continue; }
      if (c === '/' && d === '*') { state = 'block'; i += 2; out += ' '; continue; }
      if ((lang === 'yml' && c === '#') || (lang === 'sql' && c === '-' && d === '-')) {
        state = 'line'; i += 1; out += ' '; continue;
      }
      if (c === '"' || c === "'" || c === '`') { quote = c; state = 'str'; out += c; i += 1; continue; }
      out += c; i += 1; continue;
    } else if (state === 'line') {
      if (c === '\n') { state = 'code'; out += '\n'; } else out += ' ';
      i += 1; continue;
    } else if (state === 'block') {
      if (c === '*' && d === '/') { state = 'code'; out += ' '; i += 2; continue; }
      if (c === '\n') out += '\n'; else out += ' ';
      i += 1; continue;
    } else if (state === 'htmlComment') {
      if (code.substr(i, 3) === '-->') { state = 'code'; out += ' '; i += 3; continue; }
      if (c === '\n') out += '\n'; else out += ' ';
      i += 1; continue;
    } else { // str
      out += c;
      if (c === '\\' && code[i + 1]) { out += code[i + 1]; i += 2; continue; }
      if (c === quote) state = 'code';
      i += 1; continue;
    }
  }
  return out;
}

function countCodeLines(code, lang) {
  let c = 0;
  for (const line of stripComments(code, lang).split('\n')) {
    if (line.trim().length > 0) c++;
  }
  return c;
}

function langFor(file, name) {
  const ext = path.extname(name).toLowerCase();
  if (ext === '.java') return 'java';
  if (ext === '.java' && /test/i.test(path.relative(root, file))) return 'java';
  if (ext === '.vue') return 'vue';
  if (ext === '.js' || ext === '.jsx') return 'js';
  if (ext === '.ts' || ext === '.tsx' || ext === '.d.ts') return 'js';
  if (ext === '.yml' || ext === '.yaml') return 'yml';
  if (ext === '.sql') return 'sql';
  if (ext === '.json' || ext === '.scss') return 'json';
  return null;
}

// class: backend_main -> {files, lines}; specific breakdowns
function classify(file) {
  const rel = path.relative(root, file).replace(/\\/g, '/');
  if (rel.startsWith('backend/src/main/java/')) return 'backend_java';
  if (rel.startsWith('backend/src/test/java/')) return 'backend_test';
  if (rel.startsWith('backend/src/main/resources/')) {
    const base = path.basename(file);
    if (/\.sql$/.test(base)) return 'backend_sql';
    return 'backend_config';
  }
  if (rel.startsWith('frontend/src/')) {
    const base = path.basename(file);
    if (scaffoldFiles.has(base)) return 'frontend_scaffold';
    return 'frontend_code';
  }
  return 'other';
}

const stats = {};
function walk(dir) {
  let entries;
  try { entries = fs.readdirSync(dir); } catch { return; }
  for (const name of entries) {
    const full = path.join(dir, name);
    let st;
    try { st = fs.statSync(full); } catch { continue; }
    if (st.isDirectory()) {
      if (excludedDirs.has(name)) continue;
      walk(full);
    } else {
      const lang = langFor(full, name);
      if (!lang) continue;
      const cls = classify(full);
      if (cls === 'other') continue;
      if (cls === 'frontend_scaffold') continue; // auto-generated, not counted into total
      stats[cls] ??= { files: 0, lines: 0 };
      const code = fs.readFileSync(full, 'utf-8');
      // d.ts files count as code
      stats[cls].files++;
      stats[cls].lines += countCodeLines(code, lang);
    }
  }
}

walk(root);

// Also compute scaffold/config for informational breakdown
const extra = {};
function walkExtra(dir, cls) {
  let entries;
  try { entries = fs.readdirSync(dir); } catch { return; }
  for (const name of entries) {
    const full = path.join(dir, name);
    let st;
    try { st = fs.statSync(full); } catch { continue; }
    if (st.isDirectory()) { walkExtra(full, cls); continue; }
    const lang = langFor(full, name);
    if (!lang) continue;
    extra[cls] ??= { files: 0, lines: 0 };
    const code = fs.readFileSync(full, 'utf-8');
    extra[cls].files++;
    extra[cls].lines += countCodeLines(code, lang);
  }
}
walkExtra(root + '/backend/src/main/resources', 'backend_config_sql');
for (const f of ['frontend/src/frontend_placeholder']) {}
for (const key of ['frontend/src/manifest.json', 'frontend/src/pages.json', 'frontend/src/uni.scss', 'frontend/src/shime-uni.d.ts']) {
  const full = root + '/' + key;
  if (fs.existsSync(full)) {
    extra['frontend_scaffold'] ??= { files: 0, lines: 0 };
    const lang = langFor(full, path.basename(full));
    extra['frontend_scaffold'].files++;
    const code = fs.readFileSync(full, 'utf-8');
    extra['frontend_scaffold'].lines += countCodeLines(code, lang);
  }
}

console.log('=== MAIN CODE (excluding tests, generated code, comments, blank lines) ===');
console.log(JSON.stringify(stats, null, 2));
const total = Object.values(stats).reduce((a, s) => a + s.lines, 0);
const totalFiles = Object.values(stats).reduce((a, s) => a + s.files, 0);
console.log(`TOTAL_CODE_LINES=${total}`);
console.log(`TOTAL_CODE_FILES=${totalFiles}`);
console.log('=== EXCLUDED / INFORMATIONAL (config, sql, test, scaffold) ===');
const ex = { ...extra };
for (const k of ['backend_test']) if (stats[k]) { ex[k] = stats[k]; }
console.log(JSON.stringify(ex, null, 2));