#!/usr/bin/env node
'use strict';

/*
 * Every colour lives in `src/styles/tokens.css`, as a light/dark pair, and the
 * text pairs it declares read at 4.5:1 at least on both schemes.
 *
 * A colour written anywhere else is a dark-mode bug in waiting: it does not
 * follow the `color-scheme` the theme button writes, and nobody measured it.
 * So, over the whole tree:
 *   1. no stylesheet but the token file writes a colour literal — a hex, a
 *      colour function, a named colour (`transparent` and `currentColor` are
 *      not colours of their own);
 *   2. every `--color-*` of the token file is `light-dark(#hex, #hex)`;
 *   3. each text/background pair of TEXT_PAIRS reads ≥ 4.5:1 (WCAG 1.4.3) in
 *      the light half and in the dark half.
 *
 *   node scripts/check-colour-tokens.js
 */
const { readFileSync } = require('node:fs');
const { join, relative } = require('node:path');
const { sourceFiles } = require('./source-files');

const ROOT = join(__dirname, '..', 'src');
const TOKENS = join(ROOT, 'styles', 'tokens.css');

/** [text, background]: the token names, without `--color-`. */
const TEXT_PAIRS = [
  ['on-surface', 'surface'],
  ['on-surface-variant', 'surface'],
  ['primary', 'surface'],
  ['secondary', 'surface'],
  ['tertiary', 'surface'],
  ['error', 'surface'],
  ['positive', 'surface'],
  ['notice', 'surface'],
  ['notice', 'shell'],
  ['notice', 'surface-container-high'],
  ['notice', 'notice-container'],
  ['on-notice-container', 'notice-container'],
  ['outline', 'surface'],
  ['on-surface', 'shell'],
  ['on-surface-variant', 'shell'],
  ['primary', 'shell'],
  ['on-surface', 'surface-container-highest'],
  ['on-surface-variant', 'surface-container-highest'],
  ['on-surface-variant', 'surface-container-high'],
  ['on-primary', 'primary'],
  ['on-primary-container', 'primary-container'],
  ['on-secondary', 'secondary'],
  ['on-secondary-container', 'secondary-container'],
  ['on-tertiary', 'tertiary'],
  ['on-tertiary-container', 'tertiary-container'],
  ['on-error', 'error'],
  ['on-error-container', 'error-container'],
  ['inverse-on-surface', 'inverse-surface'],
  ['band-ink', 'band'],
  ...[0, 1, 2, 3, 4, 5, 6, 7].map((i) => [`on-typologie-${i}`, `typologie-${i}`]),
  ...['deficit-strong', 'deficit', 'surplus', 'surplus-strong'].map((t) => [`on-${t}`, t]),
];

const NAMED =
  'white|black|red|green|blue|gr[ae]y|yellow|orange|purple|pink|silver|navy|maroon|olive|teal|aqua|fuchsia|lime';
const LITERAL = new RegExp(
  `#[0-9a-fA-F]{3,8}\\b|\\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\\(|\\b(?:${NAMED})\\b`,
);

const stripComments = (text) =>
  text.replace(/\/\*[\s\S]*?\*\//g, ' ').replace(/(^|[^:])\/\/.*$/gm, '$1');

const failures = [];

for (const file of sourceFiles(ROOT, ['.css', '.scss'])) {
  if (file === TOKENS) continue;
  // A Sass variable (`mat.$blue-palette`) names a palette, it is no colour literal.
  const text = stripComments(readFileSync(file, 'utf8')).replace(/\$[\w-]+/g, ' ');
  // Declaration values only: a selector such as `#contenu` is not a colour.
  for (const [, value] of text.matchAll(/:\s*([^;{}]+)[;}]/g)) {
    const hit = value.match(LITERAL);
    if (hit) failures.push(`${relative(ROOT, file)}: colour "${hit[0]}" outside tokens.css`);
  }
}

const tokens = new Map();
for (const [, name, value] of stripComments(readFileSync(TOKENS, 'utf8')).matchAll(
  /--color-([a-z0-9-]+):\s*([^;]+);/g,
)) {
  const pair = value.match(/^light-dark\((#[0-9a-fA-F]{6}),\s*(#[0-9a-fA-F]{6})\)$/);
  if (pair) tokens.set(name, [pair[1], pair[2]]);
  else failures.push(`tokens.css: --color-${name} is not light-dark(#hex, #hex)`);
}

const channel = (c) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4);
const luminance = (hex) => {
  const n = Number.parseInt(hex.slice(1), 16);
  const [r, g, b] = [(n >> 16) & 255, (n >> 8) & 255, n & 255].map((v) => channel(v / 255));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const contrast = (a, b) => {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
};

for (const [text, background] of TEXT_PAIRS) {
  if (!tokens.has(text) || !tokens.has(background)) {
    failures.push(`tokens.css: pair ${text} / ${background} names an unknown token`);
    continue;
  }
  ['light', 'dark'].forEach((scheme, half) => {
    const ratio = contrast(tokens.get(text)[half], tokens.get(background)[half]);
    if (ratio < 4.5) {
      failures.push(`${text} on ${background} (${scheme}): ${ratio.toFixed(2)}:1, under 4.5:1`);
    }
  });
}

if (failures.length > 0) {
  console.error(failures.join('\n'));
  process.exit(1);
}
console.log(
  `Colour tokens: ${tokens.size} pairs, ${TEXT_PAIRS.length} text pairs at 4.5:1 or more.`,
);
