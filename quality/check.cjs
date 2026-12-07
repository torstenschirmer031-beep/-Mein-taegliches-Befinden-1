const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const engine = require('../app/src/main/assets/generator.js');
const root = __dirname;
const out = path.join(root, 'build');
const cases = fs.readFileSync(path.join(root, 'cases.tsv'), 'utf8').trimEnd().split('\n')
  .map((row, i) => {
    const [style, raw, expected, review, moods = '', limit = '500', prior = ''] = row.split('\t');
    return { id: i + 1, style: Number(style), raw, expected: expected.split(';'), review,
      moods: moods.split(',').filter(Boolean), limit: Number(limit), prior };
  });

assert.equal(cases.length, 50);
assert.equal(new Set(cases.map(item => item.raw)).size, 50);
for (const item of cases) {
  assert(item.style >= 0 && item.style <= 5 && item.limit > 0 && item.limit <= 500);
  assert(item.review && item.expected.every(Boolean));
  assert(item.moods.every(mood => engine.moods.includes(mood)));
}
assert.equal(engine.validate('Ich schlief schlecht.'), 'Ich schlief schlecht.');
assert.equal(engine.validate('Ich bin ' + '😴'.repeat(250) + '.'), null);
assert.equal(engine.validate('Ich bin müde'), null);
assert.equal(engine.validate('Der Tag war ruhig.'), null);

if (process.argv[2] === 'prepare') {
  fs.mkdirSync(out, { recursive: true });
  const requests = cases.map(test => {
    const params = [test.raw, test.moods, test.style, test.prior ? 1 : 0, test.limit, test.prior];
    return { id: test.id, limit: test.limit, prior: test.prior,
      prompt: engine.prompt(...params), retryPrompt: engine.prompt(...params, true) };
  });
  fs.writeFileSync(path.join(out, 'requests.json'), JSON.stringify(requests, null, 2));
  console.log('50 Modellfälle vorbereitet. Formprüfungen bestanden.');
} else if (process.argv[2] === 'report') {
  const responses = JSON.parse(fs.readFileSync(path.join(out, 'responses.json'), 'utf8'));
  const byId = new Map(responses.map(entry => [entry.id, entry]));
  const report = cases.map(test => {
    const response = byId.get(test.id);
    const text = engine.validate(response?.output, test.limit);
    const lower = text?.toLocaleLowerCase('de') ?? '';
    const missingMarkers = test.expected.filter(group => !group.split('|').some(marker => lower.includes(marker)));
    return { ...test, ...response, passedForm: Boolean(text && text !== test.prior),
      missingMarkers, semanticReview: 'offen' };
  });
  fs.writeFileSync(path.join(out, 'quality-report.json'), JSON.stringify(report, null, 2));
  const failures = report.filter(test => !test.passedForm || test.missingMarkers.length);
  console.log(`${50 - failures.length}/50 bestehen Form und Stichwortprüfung. Semantische Abnahme offen.`);
  if (failures.length) process.exitCode = 1;
} else {
  throw new Error('Modus prepare oder report angeben.');
}
