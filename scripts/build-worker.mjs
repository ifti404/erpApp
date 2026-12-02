import { build } from 'esbuild';

await build({
  entryPoints: ['worker/index.ts'],
  bundle: true,
  format: 'esm',
  target: 'es2022',
  platform: 'neutral',
  outfile: 'dist-worker/worker.js',
  logLevel: 'info',
});
