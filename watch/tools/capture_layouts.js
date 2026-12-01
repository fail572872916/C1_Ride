import fs from 'node:fs'
import { captureStates } from '../test/ui-harness.js'

const target = process.argv[2]
if (!target) throw new Error('Usage: node tools/capture_layouts.js <output.json>')
fs.writeFileSync(target, JSON.stringify(captureStates(), (key, value) => typeof value === 'function' ? undefined : value, 2))
console.log('Captured native widget layouts; synthetic PC checks, not watch screenshots.')
