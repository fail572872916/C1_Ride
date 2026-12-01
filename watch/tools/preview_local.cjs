// Local-only preview for the pinned Zeus 1.10.3 build engine. The stock CLI
// asks for cloud login before checking --local. No account or cloud upload is
// needed to compile and serve a package to Zepp on the same LAN.
const fs = require('node:fs')
const path = require('node:path')
const http = require('node:http')
const os = require('node:os')
const crypto = require('node:crypto')
const { createRequire } = require('node:module')

async function main() {
  const root = path.resolve(__dirname, '..')
  process.chdir(root)
  const cliPath = require.resolve('@zeppos/zeus-cli/package.json')
  const cliRoot = path.dirname(cliPath)
  const cliRequire = createRequire(cliPath)
  if (cliRequire('./package.json').version !== '1.10.3') throw new Error('Use the locked Zeus 1.10.3 dependency')
  cliRequire('module-alias')({ base: cliRoot })
  const utils = cliRequire('./private-modules/zeppos-app-utils/dist/index.js')
  const { initVariable } = cliRequire('./utils/pre-check.js')
  const { chooseBuildPackages } = cliRequire('./modules/build.js')
  const config = JSON.parse(fs.readFileSync('app.json', 'utf8'))
  const buildOnly = process.argv.includes('--build-only')
  const hostFlag = process.argv.indexOf('--host')
  let host = hostFlag >= 0 ? process.argv[hostFlag + 1] : undefined
  const addresses = Object.entries(os.networkInterfaces()).flatMap(([name, entries]) =>
    entries.filter(item => item.family === 'IPv4' && !item.internal && !/tailscale|tun|vpn|virtual|vEthernet/i.test(name))
      .map(item => item.address))
  if (host === undefined) host = addresses.find(address => /^(192\.168\.|10\.|172\.(1[6-9]|2\d|3[01])\.)/.test(address))
  if (!buildOnly && (!host || !Object.values(os.networkInterfaces()).flat().some(item => item.family === 'IPv4' && item.address === host && !item.internal))) {
    throw new Error('Use --host with a local LAN IPv4 address')
  }
  // Initialize local compiler variables through its build path, which does not
  // perform the stock preview command's cloud-login preflight.
  await initVariable({ _: ['build'], $0: 'c1-watch-local-preview' })
  await utils.modules.fetchDevices('1.10.3')
  const args = { _: ['preview'], target: 'Amazfit GTR 4', local: true }
  Object.assign(args, await chooseBuildPackages('preview', args))
  const name = await utils.modules.buildSupportV3Config(root, 'preview', {
    ...args, renameWithAppId: config.app.appId,
  })
  if (!name) throw new Error('Preview compilation failed')
  const JSZip = cliRequire('jszip')
  const zabPath = path.join(root, 'dist', name)
  const zab = await JSZip.loadAsync(fs.readFileSync(zabPath))
  const entries = Object.keys(zab.files).filter(entry => entry.endsWith('.zpk'))
  if (entries.length !== 1) throw new Error('Expected one GTR 4 device package')
  const bytes = await zab.file(entries[0]).async('nodebuffer')
  if (buildOnly) {
    const target = path.join(root, 'dist', `c1-ride-watch-${config.app.version.name}-preview.zpk`)
    fs.writeFileSync(target, bytes)
    console.log('Preview compiled without starting an installation server: ' + target)
    return
  }
  const route = `/c1-ride-watch-${config.app.version.name}.zip`
  const output = path.join(root, '.zeus')
  fs.mkdirSync(output, { recursive: true })
  let downloads = 0
  const metadataPath = path.join(output, 'local-preview.json')
  let metadata
  const server = http.createServer((request, response) => {
    if (request.method !== 'GET' || request.url.split('?')[0] !== route) {
      response.writeHead(404); response.end('Not Found'); return
    }
    response.writeHead(200, { 'Content-Type': 'application/zip', 'Content-Length': bytes.length, 'Cache-Control': 'no-store' })
    response.end(bytes)
    response.on('finish', () => {
      downloads++
      fs.writeFileSync(metadataPath, JSON.stringify({ ...metadata, downloads }, null, 2))
      console.log('Package responses completed: ' + downloads)
    })
  })
  await new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(0, host, resolve)
  })
  const url = `zpkd1://${host}:${server.address().port}${route}`
  const QRCode = cliRequire('qrcode-terminal/vendor/QRCode')
  const level = cliRequire('qrcode-terminal/vendor/QRCode/QRErrorCorrectLevel')
  const qr = new QRCode(-1, level.M)
  qr.addData(url); qr.make()
  const count = qr.getModuleCount(), size = (count + 8) * 10
  const squares = []
  for (let y = 0; y < count; y++) for (let x = 0; x < count; x++) {
    if (qr.isDark(y, x)) squares.push(`M${(x + 4) * 10},${(y + 4) * 10}h10v10h-10z`)
  }
  fs.writeFileSync(path.join(output, 'local-preview.svg'), `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}"><rect width="100%" height="100%" fill="white"/><path d="${squares.join('')}" fill="black"/></svg>`)
  metadata = { url, httpUrl: url.replace('zpkd1:', 'http:'), zabPath, zpkEntry: entries[0],
    sha256: crypto.createHash('sha256').update(bytes).digest('hex'), bytes: bytes.length, modules: qr.modules, downloads }
  fs.writeFileSync(metadataPath, JSON.stringify(metadata, null, 2))
  console.log('Local preview ready: ' + url)
  console.log('QR: .zeus/local-preview.svg (valid while this process runs; Ctrl+C stops it)')
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => server.close(() => process.exit(0)))
}

main().catch(error => { console.error('Local preview failed: ' + error.message); process.exitCode = 1 })
