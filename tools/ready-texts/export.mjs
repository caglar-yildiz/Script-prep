// Renews the copy of the memostage.com texts that the tests of both apps read. The apps themselves download the texts from the site:
//   node tools/ready-texts/export.mjs ../memostage
// The site's own tool writes them, the same one that makes the files the apps download (ReadyStore).
import { execFileSync } from 'node:child_process';
import { join, resolve } from 'node:path';

const site = resolve(process.argv[2] ?? join(import.meta.dirname, '../../../memostage'));
const out = resolve(import.meta.dirname, '../../app/src/test/resources/ready');
execFileSync(process.execPath, [join(site, 'tools/app-texts/export.mjs'), site, out], { stdio: 'inherit' });
