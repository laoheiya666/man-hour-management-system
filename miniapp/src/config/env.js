/**
 * API 基地址统一从环境变量读取（Vite：import.meta.env.VITE_*）
 *
 * H5 本地开发：默认 http://localhost:8080（可在项目根目录 .env 中改 VITE_API_BASE_URL）
 * 小程序真机调试请改为本机局域网 IP 或已部署域名，并在开发者工具中勾选「不校验合法域名」或配置服务器域名
 */
function trimSlash(url) {
  return String(url || '').replace(/\/+$/, '')
}

const fromVite = typeof import.meta !== 'undefined' && import.meta.env && import.meta.env.VITE_API_BASE_URL

// 兼容部分构建下存在的 process.env（如自定义注入）
const fromProcess =
  typeof process !== 'undefined' && process.env && process.env.VITE_API_BASE_URL

export const API_BASE_URL = trimSlash(fromVite || fromProcess || 'http://localhost:8080')
