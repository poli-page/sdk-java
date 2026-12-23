import { defineConfig } from 'astro/config';
import { fileURLToPath } from 'node:url';
import mdx from '@astrojs/mdx';
import starlight from '@astrojs/starlight';
import { unified } from '@astrojs/markdown-remark';
import { withTheme } from './src/preset/theme/with-theme.js';
import { rehypeInlineCodeBreaks } from './src/preset/theme/inline-code-breaks.js';

import {
  polipagePreset,
  enforcePageShape,
  canonicalSlugs,
  PROFILES,
} from './src/preset/index.js';

// The preset lives at docs/src/preset/. It's vendored from the
// sdk-docs-preset reference repo; see docs/src/preset/README.md.
// The `@preset` alias is what every MDX file uses to import shared
// components (e.g. `@preset/components/ApiKeyCallout.astro`) and the
// shared CSS path (`@preset/styles/poli-page.css`).
//
// The `@examples` alias points at `examples/docs/`: a page imports a file with
// `?raw` and shows it in `<Code>`. The test run compiles and runs those files.
const examplesRoot = fileURLToPath(new URL('../examples/docs', import.meta.url));
const presetRoot = fileURLToPath(new URL('./src/preset', import.meta.url));

// The site has no home page (`/` redirects to Install), so `index.mdx` is no
// longer a required page. Filter it out here rather than editing the vendored
// `src/preset/profiles.js`, so a re-sync of the preset keeps the change.
PROFILES.sdk.requiredPages = PROFILES.sdk.requiredPages.filter((page) => page !== 'index.mdx');

// The page-set lint, with the SDK profile (the default). It goes in both places:
// `markdown.processor` lints `.md` pages, `mdx()` lints `.mdx` pages.
const lint = [enforcePageShape, canonicalSlugs];

// The theme's rehype plugin keeps inline code chips whole and wraps tables so a wide
// one scrolls. It goes on the processor only, and `.mdx` pages inherit it: a
// `rehypePlugins` list on `mdx()` would replace the processor's, and with it the
// plugins Starlight adds there (Expressive Code, heading anchor links).
const rehypePlugins = [rehypeInlineCodeBreaks];

// Run `astro build` from this folder (`npm run build` in docs/): the preset
// and the lint read the pages from the working directory.
export default defineConfig({
  site: 'https://poli-page.github.io',
  base: '/sdk-java',
  // The site has no home page: `/` opens the Install page.
  redirects: { '/': '/sdk-java/getting-started/install/' },
  vite: {
    resolve: {
      alias: { '@preset': presetRoot, '@examples': examplesRoot },
    },
  },
  markdown: {
    processor: unified({ remarkPlugins: lint, rehypePlugins }),
  },
  integrations: [
    starlight(
      withTheme(
        polipagePreset({
          language: 'java',
          repo: 'poli-page/sdk-java',
          package: { kind: 'maven', name: 'page.poli:sdk' },
          minRuntime: '17',
        }),
      ),
    ),
    // After starlight(), so Starlight uses this mdx() instead of its own.
    mdx({ optimize: true, gfm: true, remarkPlugins: lint }),
  ],
});
