// Date of the last commit touching the site, so dateModified and lastmod follow
// the content instead of a hand-written date. A build without git history falls
// back to today.
import { execFileSync } from 'node:child_process';

// Absolute path: the build must not run whatever `git` a modified PATH would find
const GIT = '/usr/bin/git';

export default function build() {
  let modified = new Date().toISOString().slice(0, 10);
  try {
    const out = execFileSync(GIT, ['log', '-1', '--format=%cs', '--', '.'], { encoding: 'utf8' }).trim();
    if (/^\d{4}-\d{2}-\d{2}$/.test(out)) modified = out;
  } catch {
    // no git: keep today
  }
  // The last release tag, for softwareVersion; a clone without tags says nothing rather than guess
  let version;
  try {
    const tag = execFileSync(GIT, ['describe', '--tags', '--abbrev=0', '--match', 'v[0-9]*'], {
      encoding: 'utf8',
      stdio: ['ignore', 'pipe', 'ignore'],
    }).trim();
    if (/^v\d+\.\d+\.\d+$/.test(tag)) version = tag.slice(1);
  } catch {
    // no tag: no version
  }
  const env = process.env.ELEVENTY_ENV || 'production';
  return { modified, version, env, analytics: env === 'production' };
}
