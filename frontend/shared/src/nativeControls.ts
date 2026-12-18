import { defineComponent, h } from 'vue'

// These H5 controls retain browser labels, focus and keyboard activation.
export const NativeTextInput = defineComponent({
  inheritAttrs: false,
  props: { modelValue: { type: String, required: true } },
  emits: ['update:modelValue'],
  setup(props, { attrs, emit }) {
    return () => h('input', {
      'data-control': 'field',
      ...attrs,
      value: props.modelValue,
      onInput: (event: Event) => emit('update:modelValue', (event.target as HTMLInputElement).value),
    })
  },
})

export const NativeActionButton = defineComponent({
  inheritAttrs: false,
  setup(_props, { attrs, slots }) {
    return () => h('button', { type: 'button', 'data-control': 'button', ...attrs }, slots.default?.())
  },
})

export const NativeFileInput = defineComponent({
  inheritAttrs: false,
  setup(_props, { attrs }) {
    return () => h('input', { ...attrs, type: 'file' })
  },
})

export const NativeForm = defineComponent({
  inheritAttrs: false,
  setup(_props, { attrs, slots }) {
    return () => h('form', attrs, slots.default?.())
  },
})
