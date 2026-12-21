/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_UIUX_STAGE?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
