export const widget = { TEXT: 'TEXT', BUTTON: 'BUTTON', IMG: 'IMG', FILL_RECT: 'FILL_RECT' }
export const prop = { TEXT: 'text', MORE: 'more' }
export const align = { CENTER_H: 'center', CENTER_V: 'center' }
export const text_style = { ELLIPSIS: 'ellipsis', WRAP: 'wrap' }
export const widgets = []
export function createWidget(type, options) {
  const item = { type, options: { ...options }, deleted: false, textWrites: 0,
    setProperty(key, value) {
      if (this.deleted) throw new Error('DeletedWidget')
      if (key === prop.TEXT) this.textWrites++
      if (key === prop.MORE) Object.assign(this.options, value); else this.options[key] = value
    },
  }
  widgets.push(item); return item
}
export function deleteWidget(item) { item.deleted = true }
export function snapshot() { return widgets.filter(item => !item.deleted).map(item => ({ type: item.type, ...item.options })) }
export function reset() { widgets.length = 0 }
