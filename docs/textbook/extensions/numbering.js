'use strict'

// Checks the book's numbering against its navigation: a part is "N" (its position at the top level, from 0), a
// chapter "N.M" (its position in the part, from 1); inside a page, sections continue the page's number
// (== N.M.K, === N.M.K.L) and a heading's level equals the count of its number's components. At most four levels.
// An article nested under a chapter continues the chapter's sections: under a chapter with sections N.M.1-N.M.10
// the first nested article is N.M.11, so a number never names both a section and an article.
// The numbers are written in the sources (readable in the text and in links); this extension only verifies them, and
// every mismatch is an error, which fails the build (runtime.log.failure_level: warn).

const MAX_DEPTH = 4
const HEADING_RX = /<h([2-6])(?: [^>]*)?>([\s\S]*?)<\/h\1>/g

module.exports.register = function () {
  const logger = this.getLogger('numbering')
  this.once('navigationBuilt', ({ contentCatalog, navigationCatalog }) => {
    const pagesByUrl = new Map(contentCatalog.getPages((page) => page.out).map((page) => [page.pub.url, page]))
    for (const component of contentCatalog.getComponents()) {
      for (const { version } of component.versions) {
        for (const menu of navigationCatalog.getNavigation(component.name, version) || []) {
          walk(menu.items || [], undefined)
        }
      }
    }

    // tag::walk[]
    function walk (items, prefix, offset = 0) {
      items.forEach((item, idx) => {
        const number = prefix === undefined ? String(idx) : `${prefix}.${offset + idx + 1}`
        const page = item.urlType === 'internal' ? pagesByUrl.get(item.url) : undefined
        if (page) checkPage(page, number)
        else logger.error(`navigation entry ${number} (${item.content}) does not point to a page of the book`)
        // a part's chapters count from 1; a chapter's nested articles count on after its own sections
        const nested = page && number.split('.').length >= 2 ? sectionCount(page) : 0
        if (item.items) walk(item.items, number, nested)
      })
    }
    // end::walk[]

    function checkPage (page, number) {
      const depth = number.split('.').length
      const where = { file: page.src, source: page.src.origin }
      const title = text(page.asciidoc?.doctitle || '')
      if (!title.startsWith(number + ' ')) {
        logger.error(where, `page title "${title}" must start with "${number} " (its place in the navigation)`)
      }
      const counters = []
      let match
      HEADING_RX.lastIndex = 0
      while ((match = HEADING_RX.exec(page.contents.toString()))) {
        const level = Number(match[1]) - 1 // <h2> is a section of the page (==)
        const heading = text(match[2])
        if (depth + level > MAX_DEPTH) {
          logger.error(where, `heading "${heading}" is deeper than ${MAX_DEPTH} levels`)
          continue
        }
        counters.length = level
        counters[level - 1] = (counters[level - 1] || 0) + 1
        for (let i = 0; i < level - 1; i++) if (!counters[i]) counters[i] = 1
        const expected = [number, ...counters].join('.')
        if (!heading.startsWith(expected + ' ')) {
          logger.error(where, `heading "${heading}" must start with "${expected} " (level ${depth + level})`)
        }
      }
    }
  })
}

function sectionCount (page) {
  return (page.contents.toString().match(/<h2(?: [^>]*)?>/g) || []).length
}

function text (html) {
  return html.replace(/<[^>]+>/g, '').replace(/&#8212;/g, '—').replace(/\s+/g, ' ').trim()
}
