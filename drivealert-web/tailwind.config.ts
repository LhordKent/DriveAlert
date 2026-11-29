import type { Config } from 'tailwindcss'

const themeColor = (name: string) => `rgb(var(--color-${name}) / <alpha-value>)`

export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        'ink': themeColor('ink'),
        'raised': themeColor('raised'),
        'control': themeColor('control'),
        'strong': themeColor('strong'),
        'border': themeColor('border'),
        'border-soft': themeColor('border-soft'),
        'primary': themeColor('primary'),
        'secondary': themeColor('secondary'),
        'muted': themeColor('muted'),
        'signal': themeColor('signal'),
        'action': themeColor('action'),
        'action-pressed': themeColor('action-pressed'),
        'on-action': themeColor('on-action'),
        'signal-soft': themeColor('signal-soft'),
        'success': themeColor('success'),
        'success-soft': themeColor('success-soft'),
        'warning': themeColor('warning'),
        'warning-soft': themeColor('warning-soft'),
        'info': themeColor('info'),
        'info-soft': themeColor('info-soft'),
      },
      borderRadius: { control: '0.75rem', panel: '1rem' },
      boxShadow: { focus: '0 0 0 3px rgb(var(--color-signal) / 0.28)' },
    },
  },
  plugins: [],
} satisfies Config
