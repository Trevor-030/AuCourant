/**
 * Checks the config plugin's manifest edits (plugins/with-aucourant-native.js) with plain Node.
 * EAS builds set AUCOURANT_NO_INTERNET=1: the installed app has no internet permission, so it cannot
 * send anything anywhere. Development builds keep it to load JavaScript from the computer.
 */
const path = require('path')
const { withoutInternet } = require(path.join(__dirname, '..', 'plugins', 'with-aucourant-native.js'))

let passed = 0
const failures = []
function check(name, actual, expected) {
  const a = JSON.stringify(actual)
  const e = JSON.stringify(expected)
  if (a === e) passed++
  else failures.push(`${name}\n    expected ${e}\n    actual   ${a}`)
}

const INTERNET = 'android.permission.INTERNET'
const manifest = (perms) => ({
  manifest: { $: { 'xmlns:android': 'http://schemas.android.com/apk/res/android' }, 'uses-permission': perms.map((p) => ({ $: { 'android:name': p } })) },
})
const internet = (m) => m.manifest['uses-permission'].filter((p) => p.$['android:name'] === INTERNET)

const out = withoutInternet(manifest([INTERNET, 'android.permission.READ_SMS']))
check('internet is marked for removal', internet(out).map((p) => p.$['tools:node']), ['remove'])
check('tools namespace declared', out.manifest.$['xmlns:tools'], 'http://schemas.android.com/tools')
check('other permissions kept', out.manifest['uses-permission'].filter((p) => !p.$['tools:node']).map((p) => p.$['android:name']), ['android.permission.READ_SMS'])

// Libraries can bring the permission in during the manifest merge, so the removal is added even when it is not listed.
const added = withoutInternet(manifest(['android.permission.READ_SMS']))
check('removal added when not listed', internet(added).map((p) => p.$['tools:node']), ['remove'])
check('running twice adds no second entry', internet(withoutInternet(added)).length, 1)

console.log(`${passed} passed, ${failures.length} failed`)
for (const f of failures) console.log('FAIL ' + f)
if (failures.length) process.exitCode = 1
