import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const target = process.env.VITE_API_PROXY || 'http://127.0.0.1:9001'
const proxy = { '/api': target }

export default defineConfig({ plugins: [vue()], server: { proxy }, preview: { proxy } })
