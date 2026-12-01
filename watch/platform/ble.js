import * as ble from '@zos/ble'
import { BikeLink } from '../core/bike-link.js'

export function createBikeLink(listener) {
  return new BikeLink(ble, { setTimeout, clearTimeout }, listener)
}
