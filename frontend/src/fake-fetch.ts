import { vi } from 'vitest';

/** Stubs fetch with one JSON response per "METHOD path". */
export function fakeFetch(routes: Record<string, { status?: number; body: unknown }>) {
  const mock = vi.fn((path: string, init?: RequestInit) => {
    const route = routes[`${init?.method ?? 'GET'} ${path}`];
    if (!route) return Promise.reject(new Error(`Unexpected request ${path}`));
    return Promise.resolve(new Response(JSON.stringify(route.body), { status: route.status ?? 200 }));
  });
  vi.stubGlobal('fetch', mock);
  return mock;
}
