import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'uno.css'
import '@/styles/main.scss'
import App from './App.vue'
import router from './router'
import { setUnauthorizedHandler } from '@/utils/authEvents'
import { useAuthStore } from '@/stores/auth'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
setUnauthorizedHandler(() => {
  useAuthStore().clearSession()
})
app.use(router)
app.use(ElementPlus)
app.mount('#app')
