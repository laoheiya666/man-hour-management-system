import { defineConfig, presetUno, presetAttributify } from 'unocss'

export default defineConfig({
  presets: [presetUno(), presetAttributify()],
  theme: {
    colors: {
      brand: {
        dark: '#0f172a',
        slate: '#1e293b',
        accent: '#3b82f6',
        success: '#10b981',
        bg: '#f8fafc',
      },
    },
  },
})
