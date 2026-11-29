import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import { EditorView, runScopeHandlers } from '@codemirror/view'
import Editor from '../Editor.vue'

function setup(code: string) {
  const wrapper = mount(Editor, { props: { modelValue: code }, attachTo: document.body })
  const view = EditorView.findFromDOM(wrapper.element.querySelector('.cm-editor') as HTMLElement)!
  return { wrapper, view }
}

function press(view: EditorView, key: string, modifiers: KeyboardEventInit = {}) {
  return runScopeHandlers(view, new KeyboardEvent('keydown', { key, ...modifiers }), 'editor')
}

describe('Editor', () => {
  it('indents with Tab and outdents with Shift-Tab', () => {
    const { wrapper, view } = setup('print(1);')
    expect(press(view, 'Tab')).toBe(true)
    expect(view.state.doc.toString()).toBe('  print(1);')
    expect(press(view, 'Tab', { shiftKey: true })).toBe(true)
    expect(view.state.doc.toString()).toBe('print(1);')
    wrapper.unmount()
  })

  it('still runs the script with Ctrl-Enter', () => {
    const { wrapper, view } = setup('print(1);')
    expect(press(view, 'Enter', { ctrlKey: true })).toBe(true)
    expect(wrapper.emitted('execute')).toHaveLength(1)
    expect(view.state.doc.toString()).toBe('print(1);')
    wrapper.unmount()
  })
})
