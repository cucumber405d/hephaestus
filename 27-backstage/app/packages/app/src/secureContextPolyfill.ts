// The platform serves the portal over plain http (http://backstage.localtest.me). Browsers expose
// crypto.randomUUID only in secure contexts (https or localhost), and the new frontend system's navigation calls it.
// crypto.getRandomValues is available everywhere: build an RFC 4122 version 4 UUID from it. Deliberate: the learning
// stand stays on http (decision 2026-12-18); with HTTPS through the Gateway this file goes away.
if (typeof globalThis.crypto?.randomUUID !== 'function' && globalThis.crypto?.getRandomValues) {
  const randomUUID = (): `${string}-${string}-${string}-${string}-${string}` => {
    const b = globalThis.crypto.getRandomValues(new Uint8Array(16));
    b[6] = (b[6] & 0x0f) | 0x40; // version 4
    b[8] = (b[8] & 0x3f) | 0x80; // variant 10xx
    const h = Array.from(b, x => x.toString(16).padStart(2, '0')).join('');
    return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
  };
  Object.defineProperty(globalThis.crypto, 'randomUUID', { value: randomUUID, configurable: true });
}

export {};
