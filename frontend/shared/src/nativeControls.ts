import { defineComponent, h, ref, watch } from 'vue'

export const ChatLog = defineComponent({
  props: { position: Number },
  emits: ['follow'],
  setup(props, { slots, emit }) {
    const el = ref<HTMLDivElement>()
    watch(() => props.position, () => {
      if (el.value) el.value.scrollTop = el.value.scrollHeight
    }, { flush: 'post' })
    return () => h('div', { ref:el, role:'log', tabindex:0, 'aria-label':'聊天记录',
      onScroll() {
        const node = el.value!
        emit('follow', node.scrollHeight - node.scrollTop - node.clientHeight < 48)
      } }, slots.default?.())
  },
})

export const ChatInput = defineComponent({
  props: { modelValue: String },
  emits: ['update:modelValue','send'],
  setup(props, { emit }) {
    const el = ref<HTMLTextAreaElement>()
    watch(() => props.modelValue, () => {
      if (!el.value) return
      el.value.style.height = 'auto'
      el.value.style.height = Math.min(112, el.value.scrollHeight) + 'px'
    }, { flush:'post' })
    return () => h('textarea', { ref:el, value:props.modelValue, rows:1, maxlength:500,
      placeholder:'问问小蜂…', 'aria-label':'输入问题',
      onInput: (event:Event) => emit('update:modelValue', (event.target as HTMLTextAreaElement).value),
      onKeydown(event:KeyboardEvent) {
        if (event.key !== 'Enter' || event.shiftKey || event.isComposing || event.keyCode === 229) return
        event.preventDefault()
        emit('send')
      },
    })
  },
})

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
