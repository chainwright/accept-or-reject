// Runs lane.prepare() as the plugin does (one process per pair, --tries 1) but with the case's own cache dir.
// usage: node run_lane.js <repo> <champion.js> <outdir> <cacheDir> <defenses> "<last fight>"
'use strict';
const [repo, champ, out, cache, defenses, last] = process.argv.slice(2);
const lane = require(require('path').join(repo, 'arena/lane.js'));
const t0 = Date.now();
lane.prepare(champ, last || 'No fight yet.', out, 1, cache, +(process.env.AOR_PARALLEL || 2), +defenses || 0)
  .then(m => { process.stdout.write('\nLANE_JSON ' + JSON.stringify({ source: m.source, secs: m.secs, matters: m.matters, lines: m.lines, repeat: m.repeat || '', flat: m.flat || '', ms: Date.now() - t0, rss: process.resourceUsage().maxRSS }) + '\n'); })
  .catch(e => { process.stdout.write('\nLANE_ERR ' + String(e && e.stack || e).slice(0, 300) + '\n'); process.exitCode = 3; });
