'use strict'

// Builds the table "which chapter is where" for chapter 0.4 from the book itself: the parts and chapters in
// navigation order, the subprojects each chapter mentions ({sp-NN}) and the state of its text. The page holds the
// line "lifecycle-map::[]"; this extension replaces it with an AsciiDoc table before the page is converted, so the
// map can never disagree with the book. No placeholder, or an empty map, is an error.

const PLACEHOLDER = 'lifecycle-map::[]'
const NAV_RX = /^(\*{1,3}) xref:([^[\]]+)\[\]\s*$/
const SP_RX = /\{sp-(\d\d)\}/g

module.exports.register = function ({ config }) {
  const logger = this.getLogger('lifecycle-map')
  const target = config.page || 'intro/lifecycle-map.adoc'
  this.once('contentClassified', ({ contentCatalog }) => {
    for (const component of contentCatalog.getComponents()) {
      for (const { version } of component.versions) {
        const ctx = { component: component.name, version, module: 'ROOT' }
        const page = contentCatalog.getById({ ...ctx, family: 'page', relative: target })
        if (!page) continue
        const where = { file: page.src, source: page.src.origin }
        const source = page.contents.toString()
        if (!source.includes(PLACEHOLDER)) {
          logger.error(where, `the page has no "${PLACEHOLDER}" line for the map`)
          continue
        }
        const nav = contentCatalog.findBy({ ...ctx, family: 'nav' })[0]
        const parts = nav ? readNav(nav.contents.toString(), (relative) =>
          contentCatalog.getById({ ...ctx, family: 'page', relative })) : []
        const chapters = parts.reduce((n, p) => n + p.chapters.length, 0)
        if (!chapters) {
          logger.error(where, 'the navigation yields no chapters for the map')
          continue
        }
        page.contents = Buffer.from(source.replace(PLACEHOLDER, table(parts)))
      }
    }
  })
}

// tag::read[]
// [{ ref, chapters: [{ ref, subprojects: ['02', ...], state }] }] in navigation order; an article nested under a
// chapter (***) is listed as a chapter of the same part
function readNav (text, pageOf) {
  const parts = []
  for (const line of text.split('\n')) {
    const m = line.match(NAV_RX)
    if (!m) continue
    if (m[1] === '*') {
      parts.push({ ref: m[2], chapters: [] })
    } else if (parts.length) {
      const page = pageOf(m[2])
      const source = page ? page.contents.toString() : ''
      const subprojects = [...new Set([...source.matchAll(SP_RX)].map((s) => s[1]))].sort()
      parts[parts.length - 1].chapters.push({ ref: m[2], subprojects, state: stateOf(source) })
    }
  }
  return parts
}

// A stub still says "Текст главы — в работе"; a written chapter with an open gap still has a "Частично" or
// "Пока нет" box; anything else is done
function stateOf (source) {
  if (source.includes('Текст главы — в работе')) return 'заготовка'
  if (/^\.(Частично|Пока нет) в /m.test(source)) return 'есть пробелы'
  return 'готова'
}
// end::read[]

function table (parts) {
  const rows = []
  let done = 0
  let total = 0
  for (const part of parts) {
    part.chapters.forEach((chapter, i) => {
      total++
      if (chapter.state === 'готова') done++
      const partCell = i === 0 ? `.${part.chapters.length}+| xref:${part.ref}[]\n` : ''
      const sp = chapter.subprojects.map((n) => `{sp-${n}}`).join(', ') || '—'
      rows.push(`${partCell}| xref:${chapter.ref}[] | ${sp} | ${chapter.state}`)
    })
  }
  return [
    '[cols="2,4,2,1"]',
    '|===',
    '| Часть | Глава | Подпроекты | Текст',
    '',
    ...rows,
    '|===',
    '',
    `Готово глав: ${done} из ${total}.`,
  ].join('\n')
}
