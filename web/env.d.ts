/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 为空或未设置时，开发环境走当前页面同源 + Vite 代理 */
  readonly VITE_API_BASE?: string
  readonly VITE_WS_BASE?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<object, object, unknown>
  export default component
}
