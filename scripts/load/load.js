// k6 script: the same reads twice, first alone ("quiet"), then while documents are uploaded and
// processed ("busy"). Started by run.py, which passes the settings as environment variables.
//
// constant-arrival-rate: requests start on a fixed schedule, whether or not earlier ones came back.
// With a fixed number of looping users instead, a slow server would get fewer requests just when
// it is slow, and the bad moments would be missing from the result ("coordinated omission").
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';

const BASE = __ENV.BASE;
const TOKENS = JSON.parse(__ENV.TOKENS);
const RATE = Number(__ENV.READ_RATE);
const SECONDS = Number(__ENV.SECONDS);
const UPLOADS = Number(__ENV.UPLOADS);
// Java compiles hot code to machine code while it runs, which takes most of the CPU at first (seen
// with top: 35 of 89 CPU seconds). So the warm-up is long and does everything the test does.
const WARMUP = Number(__ENV.WARMUP);
const WARM_UPLOADS = Number(__ENV.WARM_UPLOADS);

const files = [];
for (let i = 0; i < WARM_UPLOADS + UPLOADS; i++) {
  files.push(open(`/pdfs/doc-${String(i).padStart(3, '0')}.pdf`, 'b'));
}

const reads = (startTime) => ({
  executor: 'constant-arrival-rate', exec: 'read', rate: RATE, timeUnit: '1s', duration: `${SECONDS}s`,
  startTime: `${startTime}s`, preAllocatedVUs: 50, maxVUs: 300, gracefulStop: '10s',
});

export const options = {
  scenarios: {
    warmup: { ...reads(0), duration: `${WARMUP}s` },
    warmup_upload: {
      executor: 'shared-iterations', exec: 'warmUpload', vus: 2, iterations: WARM_UPLOADS, startTime: '2s',
    },
    quiet: reads(WARMUP),
    busy: reads(WARMUP + SECONDS),
    // All uploads in the first third, so a backlog builds up and processing runs during "busy".
    upload: {
      executor: 'constant-arrival-rate', exec: 'upload', rate: UPLOADS, timeUnit: `${Math.ceil(SECONDS / 3)}s`,
      duration: `${Math.ceil(SECONDS / 3)}s`, startTime: `${WARMUP + SECONDS}s`, preAllocatedVUs: 10, maxVUs: 50,
    },
  },
  // A threshold per scenario is what makes k6 report each one separately. These never fail a run.
  thresholds: Object.fromEntries(['quiet', 'busy', 'upload'].flatMap((s) => [
    [`http_req_duration{scenario:${s}}`, ['max>=0']], [`http_req_failed{scenario:${s}}`, ['rate>=0']],
    [`dropped_iterations{scenario:${s}}`, ['count>=0']]])),
  summaryTrendStats: ['count', 'med', 'p(95)', 'p(99)', 'max'],
};

const auth = () => ({ headers: { Authorization: `Bearer ${TOKENS[Math.floor(Math.random() * TOKENS.length)]}` } });

// A quarter each: no query of its own, a list, notifications, and a vector search.
const PATHS = ['/me', '/documents', '/notifications', '/search?q=terran+polo+sevi'];

export function read() {
  const response = http.get(BASE + PATHS[Math.floor(Math.random() * PATHS.length)], auth());
  check(response, { 'read is 200': (r) => r.status === 200 });
}

function send(i, name) {
  const response = http.post(`${BASE}/documents`, { file: http.file(files[i], name, 'application/pdf') }, auth());
  check(response, { 'upload is 202': (r) => r.status === 202 });
}

// iterationInTest counts across all virtual users, so every file is sent once.
export function warmUpload() {
  const i = exec.scenario.iterationInTest;
  send(i, `warm-${i}.pdf`);
}

export function upload() {
  const i = exec.scenario.iterationInTest;
  if (i < UPLOADS) {  // the executor may start one more at the very end
    send(WARM_UPLOADS + i, `doc-${i}.pdf`);
  }
}

export function handleSummary(data) {
  return { stdout: JSON.stringify(data) };
}
