import pluginVue from 'eslint-plugin-vue'
import { defineConfigWithVueTs, vueTsConfigs } from '@vue/eslint-config-typescript'
import globals from 'globals'

export default defineConfigWithVueTs(
  {
    ignores: ['dist/**', 'node_modules/**', 'mock-public/**', 'src/api/schema.d.ts'],
  },
  pluginVue.configs['flat/recommended'],
  vueTsConfigs.recommended,
  {
    languageOptions: {
      globals: { ...globals.browser },
    },
    rules: {
      // Pure layout preferences; readability is handled in review, not by the linter.
      'vue/max-attributes-per-line': 'off',
      'vue/singleline-html-element-content-newline': 'off',
      // All backend traffic must go through src/api/client.ts (Gateway only).
      'no-restricted-globals': [
        'error',
        { name: 'XMLHttpRequest', message: 'Use the Gateway client in src/api/client.ts.' },
      ],
    },
  },
)
