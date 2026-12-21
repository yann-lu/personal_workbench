import { config } from 'md-editor-v3'
import hljs from 'highlight.js/lib/core'
import javascript from 'highlight.js/lib/languages/javascript'
import typescript from 'highlight.js/lib/languages/typescript'
import xml from 'highlight.js/lib/languages/xml'
import css from 'highlight.js/lib/languages/css'
import json from 'highlight.js/lib/languages/json'
import java from 'highlight.js/lib/languages/java'
import python from 'highlight.js/lib/languages/python'
import bash from 'highlight.js/lib/languages/bash'
import sql from 'highlight.js/lib/languages/sql'
import yaml from 'highlight.js/lib/languages/yaml'
import markdownLang from 'highlight.js/lib/languages/markdown'
import 'md-editor-v3/lib/style.css'
import { stripYamlFrontMatter } from '@/shared/lib/yaml-front-matter'

export const LOCAL_NOTE_EDITOR_ID = 'wb-local-notes-editor'

export const localNoteToolbarsExclude = [
  'mermaid',
  'katex',
  'github',
  'save',
  'fullscreen',
  'pageFullscreen',
  'htmlPreview',
] as const

for (const [name, lang] of [
  ['javascript', javascript],
  ['js', javascript],
  ['typescript', typescript],
  ['ts', typescript],
  ['xml', xml],
  ['html', xml],
  ['css', css],
  ['json', json],
  ['java', java],
  ['python', python],
  ['py', python],
  ['bash', bash],
  ['sh', bash],
  ['sql', sql],
  ['yaml', yaml],
  ['yml', yaml],
  ['markdown', markdownLang],
  ['md', markdownLang],
] as const) {
  hljs.registerLanguage(name, lang)
}

/** 禁用 mermaid/katex/echarts 等外网 CDN 扩展；预览解析时剥离 YAML front matter */
config({
  editorExtensions: {
    highlight: { instance: hljs },
    mermaid: { js: '' },
    katex: { js: '', css: '' },
    echarts: { js: '' },
    prettier: { standaloneJs: '', parserMarkdownJs: '' },
    cropper: { js: '', css: '' },
    screenfull: { js: '' },
  },
  markdownItConfig(md, { editorId }) {
    if (editorId !== LOCAL_NOTE_EDITOR_ID) return
    md.core.ruler.before('normalize', 'wb-strip-yaml-frontmatter', (state) => {
      state.src = stripYamlFrontMatter(state.src)
      return true
    })
  },
})