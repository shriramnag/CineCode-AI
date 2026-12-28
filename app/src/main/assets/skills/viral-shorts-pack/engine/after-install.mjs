// Playwright ke andar ki extra skills hatao, taaki OpenCode sirf hamari skill dekhe.
import fs from 'node:fs';import path from 'node:path';import{fileURLToPath}from'node:url';
const n=path.join(path.dirname(fileURLToPath(import.meta.url)),'..','node_modules');
for(const p of['playwright-core','playwright'])fs.rmSync(path.join(n,p,'lib','tools','skills'),{recursive:true,force:true});
