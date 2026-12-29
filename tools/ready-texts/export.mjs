// Renews the copy of the memostage.com texts inside the apps (the iPhone app takes the same folder, see ios/project.yml):
//   node tools/ready-texts/export.mjs ../memostage
// The site's own tool writes them, the same one that makes the files the installed apps download (ReadyStore).
import { execFileSync } from 'node:child_process';
import { join, resolve } from 'node:path';

const site = resolve(process.argv[2] ?? join(import.meta.dirname, '../../../memostage'));
const out = resolve(import.meta.dirname, '../../app/src/main/assets/ready');
execFileSync(process.execPath, [join(site, 'tools/app-texts/export.mjs'), site, out], { stdio: 'inherit' });
