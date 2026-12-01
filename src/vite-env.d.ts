/// <reference types="vite/client" />

interface ImportMetaEnv {
  // URL du Worker Mago, ex. https://mago-api.<compte>.workers.dev
  readonly VITE_API_URL: string;
  readonly VITE_APP_VERSION?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
