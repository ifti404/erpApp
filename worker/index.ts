import { ensureSchema, type Env } from './db';
import { handleApi } from './routes';

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === '/api' || url.pathname.startsWith('/api/')) {
      return handleApi(request, env, url);
    }

    if (request.method !== 'GET' && request.method !== 'HEAD') {
      return new Response('Method not allowed', { status: 405 });
    }

    // Make sure the database is ready before the app can create its first account.
    try {
      await ensureSchema(env.DB);
    } catch (error) {
      console.error('schema failed', error);
    }

    const asset = await env.ASSETS.fetch(request);
    if (asset.status === 404 && !url.pathname.includes('.')) {
      const indexUrl = new URL('/index.html', url.origin);
      return env.ASSETS.fetch(new Request(indexUrl.toString(), { method: 'GET' }));
    }
    return asset;
  },
} satisfies ExportedHandler<Env>;
