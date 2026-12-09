import test from 'node:test';
import assert from 'node:assert/strict';
import { runBrainStreamWithFallbackGuard } from './src/index.ts';

const encoder = new TextEncoder();
const emptyStream = () => new ReadableStream({ start(controller) { controller.close(); } });
const textStream = (text) => new ReadableStream({
  start(controller) {
    controller.enqueue(encoder.encode(`data: ${JSON.stringify({ choices: [{ delta: { content: text } }] })}\n\n`));
    controller.enqueue(encoder.encode('data: [DONE]\n\n'));
    controller.close();
  },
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
