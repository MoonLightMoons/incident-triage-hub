import { Marked } from 'marked'
import DOMPurify from 'dompurify'

/**
 * 基于 marked（GFM + 换行）与 DOMPurify 的安全 Markdown 渲染器：
 * - 完整支持标题（H1–H6）、嵌套列表、表格、围栏代码块（含任意语言标识与流式未闭合）、引用、行内代码与链接；
 * - 通过 DOMPurify 白名单清洗 HTML，严格防止 XSS；
 * - 自动为外链补充 rel="noopener noreferrer" 与 target="_blank"，并为表格包裹横向滚动容器。
 */
const md = new Marked({
  gfm: true,
  breaks: true,
})

const PURIFY_CONFIG = {
  ALLOWED_TAGS: [
    'h1',
    'h2',
    'h3',
    'h4',
    'h5',
    'h6',
    'p',
    'br',
    'hr',
    'strong',
    'b',
    'em',
    'i',
    'del',
    's',
    'code',
    'pre',
    'blockquote',
    'ul',
    'ol',
    'li',
    'table',
    'thead',
    'tbody',
    'tr',
    'th',
    'td',
    'a',
    'input',
  ],
  ALLOWED_ATTR: ['href', 'title', 'class', 'type', 'checked', 'disabled'],
  ALLOW_DATA_ATTR: false,
}

let hookInstalled = false
function ensureHook() {
  if (hookInstalled) return
  hookInstalled = true
  DOMPurify.addHook('afterSanitizeAttributes', (node) => {
    if (node.tagName === 'A') {
      const href = node.getAttribute('href') || ''
      if (/^https?:\/\//i.test(href)) {
        node.setAttribute('target', '_blank')
        node.setAttribute('rel', 'noopener noreferrer')
      } else {
        node.removeAttribute('href')
      }
    }
    if (node.tagName === 'INPUT') {
      if (node.getAttribute('type') === 'checkbox') {
        node.setAttribute('disabled', '')
      } else {
        node.remove()
      }
    }
  })
}

export function renderMarkdown(source: string): string {
  if (!source) return ''
  ensureHook()
  const rawHtml = md.parse(source, { async: false }) as string
  const clean = DOMPurify.sanitize(rawHtml, PURIFY_CONFIG)
  return clean.replace(/<table>([\s\S]*?)<\/table>/g, '<div class="md-table-wrap"><table>$1</table></div>')
}
