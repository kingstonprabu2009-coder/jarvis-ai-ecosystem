import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { runBrainStreamWithFallbackGuard, measureGlmOnlyFirstToken, json, geminiRealtimeAudioPayload, extractModelText, geminiLiveSetup } from './src/index.ts';

const encoder = new TextEncoder();
const emptyStream = () => new ReadableStream({ start(controller) { controller.close(); } });
const textStream = (text) => new ReadableStream({
  start(controller) {
    controller.enqueue(encoder.encode(`data: ${JSON.stringify({ choices: [{ delta: { content: text } }] })}\n\n`));
    controller.enqueue(encoder.encode('data: [DONE]\n\n'));
    controller.close();
  },
});
test('model response extraction normalizes supported envelopes and ignores non-text reasoning', () => {
  assert.equal(extractModelText({ response: '  direct answer  ', output_text: 'ignored later' }), 'direct answer');
  assert.equal(extractModelText({ choices: [{ message: { content: [{ type: 'text', text: 'choice answer' }] } }] }), 'choice answer');
  assert.equal(extractModelText({ result: { response: { text: 'nested result' } } }), 'nested result');
  assert.equal(extractModelText({ output: [{ content: [{ text: 'output block' }] }] }), 'output block');
  assert.equal(extractModelText({ choices: [{ message: { reasoning: 'private reasoning' } }] }), '');
});

const readAll = async (stream) => {
  const reader = stream.getReader(); let output = '';
  while (true) { const part = await reader.read(); if (part.done) break; output += new TextDecoder().decode(part.value); }
  return output;
};

test('empty primary stream retries fallback and returns its answer', async () => {
  const calls = [];
  const env = {
    JARVIS_BRAIN_FAST_FALLBACK: 'false',
    AI: { async run(model) { calls.push(model); return calls.length === 1 ? emptyStream() : textStream('Fallback answer'); } },
  };
  const result = await runBrainStreamWithFallbackGuard(env, '@cf/zai-org/glm-4.7-flash', { stream: true });
  assert.equal(result.fallback, true);
  assert.equal(result.model, '@cf/meta/llama-3.1-8b-instruct-fast');
  assert.match(await readAll(result.stream), /Fallback answer/);
  assert.equal(calls.length, 2);
});

test('empty primary and fallback streams return the short Tanglish apology', async () => {
  const calls = [];
  const env = {
    JARVIS_BRAIN_FAST_FALLBACK: 'false',
    AI: { async run(model) { calls.push(model); return emptyStream(); } },
  };
  const result = await runBrainStreamWithFallbackGuard(env, '@cf/zai-org/glm-4.7-flash', { stream: true });
  assert.equal(result.fallback, true);
  assert.equal(calls.length, 2);
  assert.match(await readAll(result.stream), /Konjam thirumba sollunga/);
});

test('reasoning-only primary stream is not treated as a user-facing answer', async () => {
  const calls = [];
  const reasoningOnly = new ReadableStream({ start(controller) {
    controller.enqueue(encoder.encode(`data: ${JSON.stringify({ choices: [{ delta: { reasoning_content: 'private reasoning' } }] })}\n\n`));
    controller.close();
  } });
  const env = {
    JARVIS_BRAIN_FAST_FALLBACK: 'false',
    AI: { async run(model) { calls.push(model); return calls.length === 1 ? reasoningOnly : textStream('Safe answer'); } },
  };
  const result = await runBrainStreamWithFallbackGuard(env, '@cf/zai-org/glm-4.7-flash', { stream: true });
  assert.equal(result.fallback, true);
  const output = await readAll(result.stream);
  assert.match(output, /Safe answer/);
  assert.doesNotMatch(output, /private reasoning/);
});


test('benchmark slow-primary simulation fires the production fallback after 600ms', async () => {
  const calls = [];
  const env = {
    JARVIS_BRAIN_FAST_FALLBACK: 'true',
    JARVIS_BRAIN_FALLBACK_AFTER_MS: '600',
    AI: { async run(model) { calls.push(model); return textStream(model.includes('llama') ? 'Fallback answer' : 'Delayed primary answer'); } },
  };
  const started = Date.now();
  const result = await runBrainStreamWithFallbackGuard(env, '@cf/zai-org/glm-4.7-flash', { stream: true }, 1700);
  const elapsed = Date.now() - started;
  assert.equal(result.fallback, true);
  assert.equal(result.model, '@cf/meta/llama-3.1-8b-instruct-fast');
  assert.ok(result.fallback_trigger_ms >= 600 && result.fallback_trigger_ms < 750, `fallback trigger was ${result.fallback_trigger_ms}ms`);
  assert.ok(elapsed >= 600, `simulation elapsed only ${elapsed}ms`);
  assert.match(await readAll(result.stream), /Fallback answer/);
  await new Promise(resolve => setTimeout(resolve, 250));
  assert.ok(calls.includes('@cf/meta/llama-3.1-8b-instruct-fast'));
});


test('GLM first non-empty token before 600ms prevents any Llama fallback request', async () => {
  const calls = [];
  const env = { JARVIS_BRAIN_FAST_FALLBACK: 'true', JARVIS_BRAIN_FALLBACK_AFTER_MS: '600', AI: { async run(model, inputs) { calls.push({model, inputs}); return textStream('Fast GLM answer'); } } };
  const result = await runBrainStreamWithFallbackGuard(env, '@cf/zai-org/glm-4.7-flash', { messages: [{role:'system',content:'JARVIS persona'}], stream: true });
  assert.equal(result.fallback, false);
  assert.equal(result.model, '@cf/zai-org/glm-4.7-flash');
  assert.equal(calls.length, 1);
  assert.equal(calls[0].inputs.messages[0].content, 'JARVIS persona');
  assert.match(await readAll(result.stream), /Fast GLM answer/);
});


test('GLM-only benchmark samples primary directly with fallback disabled', async () => {
  const calls = [];
  const result = await measureGlmOnlyFirstToken({ AI: { async run(model) { calls.push(model); return textStream('GLM-only answer'); } } }, 'JARVIS latency check');
  assert.equal(result.status, 'ok');
  assert.ok(Number.isFinite(result.first_token_ms));
  assert.deepEqual(calls, ['@cf/zai-org/glm-4.7-flash']);
});


test('every Worker 503 JSON response includes a bounded stage and reason', async () => {
  const specific = json({ error: 'Gemini upstream timed out', stage: 'upstream_connect', reason: 'upstream_timeout' }, 503);
  assert.equal(specific.status, 503);
  assert.equal(specific.headers.get('x-jarvis-error-stage'), 'upstream_connect');
  assert.equal(specific.headers.get('x-jarvis-error-reason'), 'upstream_timeout');
  assert.deepEqual(await specific.json(), {
    error: 'Gemini upstream timed out',
    stage: 'upstream_connect',
    reason: 'upstream_timeout',
  });

  const generic = json({ error: 'Temporary unavailable' }, 503);
  const body = await generic.json();
  assert.equal(body.stage, 'worker_request');
  assert.equal(body.reason, 'temporary_unavailable');
  assert.ok(body.reason.length <= 80);

  const secretBearing = json({ error: 'Upstream failed with Bearer SUPER_SECRET_VALUE' }, 503);
  const safeBody = await secretBearing.json();
  assert.doesNotMatch(JSON.stringify(safeBody), /SUPER_SECRET_VALUE/);
});


test('Gemini Live input transcription supplies Tamil and Indian English language hints', () => {
  const setup = geminiLiveSetup({ JARVIS_GEMINI_LIVE_MODEL: 'gemini-3.1-flash-live-preview', JARVIS_GEMINI_VOICE_NAME: 'Achird' }, null).setup;
  assert.deepEqual(setup.inputAudioTranscription, { languageCodes: ['ta-IN', 'en-IN'] });
  assert.equal(setup.model, 'models/gemini-3.1-flash-live-preview');
  assert.deepEqual(setup.generationConfig.responseModalities, ['AUDIO']);
  assert.equal(setup.generationConfig.speechConfig.languageCode, 'ta-IN');
});

test('Gemini Live PCM uses the current realtimeInput.audio field', () => {
  assert.deepEqual(geminiRealtimeAudioPayload("AQID"), {
    realtimeInput: { audio: { mimeType: "audio/pcm;rate=16000", data: "AQID" } },
  });
});


test('Gemini Live uses manual VAD, immediate barge-in queue clearing, and voice communication playback', async () => {
  const worker = await readFile(new URL('./src/index.ts', import.meta.url), 'utf8');
  const client = await readFile(new URL('../../app/src/main/java/com/kingston/jarvis/voice/GeminiLiveVoiceClient.kt', import.meta.url), 'utf8');
  assert.match(worker, /automaticActivityDetection:\{\s*disabled:true\s*\}/);
  assert.match(worker, /gemini_activity_signal_failed/);
  assert.match(client, /activityStart/);
  assert.match(client, /activityEnd/);
  assert.match(client, /pendingActivityStart/);
  assert.match(client, /clearQueuedAudioWrites\("mic_barge_in"\)/);
  assert.match(client, /AudioAttributes\.USAGE_VOICE_COMMUNICATION/);
  assert.match(client, /maxOf\(minimum, 4_800\)/);
});

test('model response normalizer accepts supported nested Workers AI text envelopes', () => {
  assert.equal(extractModelText({ response: 'direct response' }), 'direct response');
  assert.equal(extractModelText({ choices: [{ message: { content: 'chat completion' } }] }), 'chat completion');
  assert.equal(extractModelText({ output_text: 'output text' }), 'output text');
  assert.equal(extractModelText({ result: { response: { text: 'nested result' } } }), 'nested result');
  assert.equal(extractModelText({ output: [{ content: [{ text: 'content block' }] }] }), 'content block');
  assert.equal(extractModelText({ choices: [{ message: { reasoning_content: 'private reasoning' } }] }), '');
});

test('primary brain model remains GLM-4.7-flash', async () => {
  const source = await readFile(new URL('./src/index.ts', import.meta.url), 'utf8');
  assert.match(source, /const MODEL_DEFAULT = "@cf\/zai-org\/glm-4\.7-flash"/);
});


test('manual-VAD PCM brackets streamed audio with activityStart and activityEnd', async () => {
  const smoke = await readFile(new URL('../../scripts/gemini_live_pcm_smoke.py', import.meta.url), 'utf8');
  const client = await readFile(new URL('../../app/src/main/java/com/kingston/jarvis/voice/GeminiLiveVoiceClient.kt', import.meta.url), 'utf8');
  const mic = await readFile(new URL('../../app/src/main/java/com/kingston/jarvis/voice/MicrophoneCapture.kt', import.meta.url), 'utf8');
  assert.match(smoke, /realtimeInput.*activityStart/);
  assert.match(smoke, /realtimeInput.*activityEnd/);
  assert.doesNotMatch(smoke, /pcm \+= bytes\(/);
  assert.match(client, /put\("activityStart", JSONObject\(\)\)/);
  assert.match(client, /put\("activityEnd", JSONObject\(\)\)/);
  assert.match(mic, /streaming && wasSpeech\) emitPcm\(packet\).*send quiet frames too/);
  assert.match(mic, /LIVE_MIC_PRE_ROLL_FRAMES = 10/);
});


test('non-stream brain requests keep GLM-4.7-Flash primary for Tamil and Tanglish', async () => {
  const source = await readFile(new URL('./src/index.ts', import.meta.url), 'utf8');
  assert.ok(source.includes("const tanglish=/\\b(naan|nan|nee|neenga"));
  assert.ok(source.includes("const model: string = env.JARVIS_MODEL === MODEL_DEFAULT ? env.JARVIS_MODEL : MODEL_DEFAULT;"));
  assert.ok(!source.includes("const model=voiceMode?MODEL_DEFAULT:"));
});


test('automatic conversation memory is opt-in; explicit memory saves remain available', async () => {
  const source = await readFile(new URL('./src/index.ts', import.meta.url), 'utf8');
  assert.equal(source.split('if(env.JARVIS_AUTO_MEMORY==="true"&&!sensitive)').length - 1, 2);
  assert.ok(source.includes('memory_saved:env.JARVIS_AUTO_MEMORY==="true"&&!sensitive'));
  assert.ok(source.includes('if(path==="/v1/memory"&&method==="POST")'));
  assert.ok(source.includes('ORDER BY created_at DESC LIMIT 200'));
});

test('plugin permission center exposes explicit scoped grant, revoke, and local audit controls', async () => {
  const app = await readFile(new URL('../../app/src/main/java/com/kingston/jarvis/MainActivity.kt', import.meta.url), 'utf8');
  assert.match(app, /PLUGIN PERMISSION CENTER/);
  assert.match(app, /Exact scopes · comma separated/);
  assert.match(app, /\.grant\(pluginIdInput,scopes\)/);
  assert.match(app, /\.revoke\(grant\.pluginId\)/);
  assert.match(app, /\.audit\(\)/);
  assert.match(app, /cloud\.currentUserNamespace\(\)/);
});

test('plugin gateway checks scoped authorization before and after confirmation and audits outcomes', async () => {
  const gateway = await readFile(new URL('../../app/src/main/java/com/kingston/jarvis/plugins/PluginActionGateway.kt', import.meta.url), 'utf8');
  assert.match(gateway, /!valid\(request\) \|\| !consent\.authorize/);
  assert.match(gateway, /confirm\(request\)/);
  assert.match(gateway, /if \(!consent\.authorize\(request\.pluginId, request\.action, request\.scope\)\) return Result\.Denied/);
  assert.match(gateway, /:CANCELLED/);
  assert.match(gateway, /:FAILED/);
});

test('cloud client stores bearer tokens only in secure storage and clears local session on logout', async () => {
  const client = await readFile(new URL('../../app/src/main/java/com/kingston/jarvis/brain/CloudBrainClient.kt', import.meta.url), 'utf8');
  assert.match(client, /secureStore\.put\(SESSION_KEY,value\)/);
  assert.match(client, /secureStore\.delete\(SESSION_KEY\)/);
  assert.match(client, /remove\("token"\).*remove\("token_expires_at_ms"\).*remove\("role"\).*remove\("email"\).*remove\("user_id"\)/);
  assert.match(client, /if\(session\.isNotBlank\(\)\)executor\.execute/);
  assert.doesNotMatch(client, /putString\("token",\s*value\)/);
});

test('Worker auth hashes bearer sessions, enforces expiry, and revokes only the logged-in session', async () => {
  const source = await readFile(new URL('./src/index.ts', import.meta.url), 'utf8');
  assert.match(source, /SELECT user_id FROM sessions WHERE token_hash=\? AND expires_at>\?/);
  assert.match(source, /authAttemptAllowed\(req,env,"login",900,10,internalTestIp\)/);
  assert.match(source, /authAttemptAllowed\(req,env,"register",3600,5,internalTestIp\)/);
  assert.match(source, /DELETE FROM sessions WHERE token_hash=\?/);
  assert.match(source, /if\(path==="\/v1\/auth\/logout"&&method==="POST"\)/);
  assert.doesNotMatch(source, /refresh_token/);
});

test('Worker auth and public upstream requests have bounded rate-limit and timeout guards', async () => {
  const source = await readFile(new URL('./src/index.ts', import.meta.url), 'utf8');
  const migration = await readFile(new URL('./migrations/0005_auth_rate_limits.sql', import.meta.url), 'utf8');
  assert.match(migration, /PRIMARY KEY \(ip_hash, action\)/);
  assert.match(source, /attempts=CASE WHEN auth_rate_limits\.window_start=excluded\.window_start THEN auth_rate_limits\.attempts\+1 ELSE 1 END/);
  assert.match(source, /AbortSignal\.timeout\(4500\)/);
  assert.match(source, /AbortSignal\.timeout\(4000\)/);
  assert.match(source, /AbortSignal\.timeout\(7000\)/);
  assert.match(source, /retry-after/);
});
