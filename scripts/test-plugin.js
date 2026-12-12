/**
 * Checks the config plugin's manifest edits (plugins/with-aucourant-native.js) with plain Node.
 * EAS builds set AUCOURANT_NO_INTERNET=1: the installed app has no internet permission, so it cannot
 * send anything anywhere. Development builds keep it to load JavaScript from the computer.
 */
const path = require('path')
const fs = require('fs')
const os = require('os')
const { withoutInternet, withInsightsManifest, copyResources } = require(path.join(__dirname, '..', 'plugins', 'with-aucourant-native.js'))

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

// Insights: boot permission and a private receiver for the weekly alarm and system broadcasts.
const BOOT = 'android.permission.RECEIVE_BOOT_COMPLETED'
const withApp = (perms) => ({ manifest: { $: {}, 'uses-permission': perms.map((p) => ({ $: { 'android:name': p } })), application: [{ $: {} }] } })
const ins = withInsightsManifest(withApp(['android.permission.READ_SMS', 'android.permission.POST_NOTIFICATIONS']))
const names = ins.manifest['uses-permission'].map((p) => p.$['android:name'])
check('boot permission added', names.filter((n) => n === BOOT).length, 1)
check('notification permission not duplicated', names.filter((n) => n === 'android.permission.POST_NOTIFICATIONS').length, 1)
const recv = ins.manifest.application[0].receiver.filter((r) => r.$['android:name'] === 'com.aucourant.nativebridge.InsightsReceiver')
check('one InsightsReceiver', recv.length, 1)
check('receiver not exported', recv[0] && recv[0].$['android:exported'], 'false')
check(
  'receiver system actions',
  recv[0] && recv[0]['intent-filter'][0].action.map((a) => a.$['android:name']).sort(),
  ['android.intent.action.BOOT_COMPLETED', 'android.intent.action.MY_PACKAGE_REPLACED', 'android.intent.action.TIMEZONE_CHANGED', 'android.intent.action.TIME_SET'],
)
const again = withInsightsManifest(ins)
check('insights twice adds nothing', [again.manifest['uses-permission'].filter((p) => p.$['android:name'] === BOOT).length, again.manifest.application[0].receiver.length], [1, 1])
check('internet still removed with insights', internet(withoutInternet(again)).map((p) => p.$['tools:node']), ['remove'])

// The notification's small icon is copied into res/drawable on prebuild, white on transparent.
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'aucourant-plugin-'))
copyResources(path.join(__dirname, '..'), tmp)
const iconFile = path.join(tmp, 'res', 'drawable', 'ic_stat_aucourant.xml')
check('notification icon written', fs.existsSync(iconFile), true)
const iconXml = fs.existsSync(iconFile) ? fs.readFileSync(iconFile, 'utf8') : ''
check('notification icon is a white vector', [iconXml.includes('<vector'), iconXml.includes('#FFFFFFFF'), /#FF(?!FFFF)/.test(iconXml.replace(/#FFFFFFFF/g, ''))], [true, true, false])
fs.rmSync(tmp, { recursive: true, force: true })

console.log(`${passed} passed, ${failures.length} failed`)
for (const f of failures) console.log('FAIL ' + f)
if (failures.length) process.exitCode = 1
