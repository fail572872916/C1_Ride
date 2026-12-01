import * as fs from '@zos/fs'
import { createRideStore } from '../core/files.js'

export const rideStore = createRideStore(fs)
