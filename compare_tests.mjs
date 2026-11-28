import fs from 'fs';

const oldCodeBuf = fs.readFileSync('old_runner.mjs');
// Check if utf16le
const oldCode = (oldCodeBuf[0] === 0xff && oldCodeBuf[1] === 0xfe) 
  ? oldCodeBuf.toString('utf16le')
  : oldCodeBuf.toString('utf8');

const newCode = fs.readFileSync('worker/test_runner.mjs', 'utf8');

function extractTests(code) {
  const lines = code.split(/\r?\n/);
  const tests = [];
  for (const line of lines) {
    const m = line.match(/^\s*await test\("([^"]+)"/);
    if (m) tests.push(m[1]);
  }
  return tests;
}

const oldTests = extractTests(oldCode);
const newTests = extractTests(newCode);

console.log('Old tests defined in file (439f623):', oldTests.length);
console.log('New tests defined in file (HEAD):', newTests.length);

const oldSet = new Set(oldTests);
const newSet = new Set(newTests);

const removed = oldTests.filter(t => !newSet.has(t));
const added = newTests.filter(t => !oldSet.has(t));

console.log('Removed count:', removed.length);
console.log('Removed list:', removed);
console.log('Added count:', added.length);
console.log('Added list:', added);
