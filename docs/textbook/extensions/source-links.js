'use strict'

// Every listing included from the repository gets a title linking to the file on GitHub - for a tagged fragment, to
// its exact lines. The book shows what explains how a thing works; the rest is one click away, in the real file.
// Listings that already have a title are left alone. An example root without a repository directory in the config is
// an error, so a new subproject cannot be included without its links.
//
//   - require: ./extensions/source-links.js
//     repo_url: https://github.com/cucumber405d/hephaestus/blob/main
//     examples: { '14': 14-contracts-grpc, textbook: docs/textbook }

const LISTING_RX =
  /^(\.[^\n]*\n)?(\[source[^\]\n]*\]\n-{4}\n)include::example\$([^/\[\n]+)\/([^\[\n]+)\[([^\]\n]*)\]/gm

module.exports.register = function ({ config }) {
  const logger = this.getLogger('source-links')
  const repoUrl = String(config.repoUrl || '').replace(/\/$/, '')
  const roots = config.examples || {}
  this.once('contentClassified', ({ contentCatalog }) => {
    for (const page of contentCatalog.getPages()) {
      const source = page.contents.toString()
      if (!source.includes('include::example$')) continue
      const { component, version, module } = page.src
      const where = { file: page.src, source: page.src.origin }
      const linked = source.replace(LISTING_RX, (match, title, block, root, relative, attrs) => {
        if (title) return match
        const dir = roots[root]
        if (!dir) {
          logger.error(where, `no repository directory for example root "${root}" (source-links examples)`)
          return match
        }
        const example = contentCatalog.getById({ component, version, module, family: 'example', relative: `${root}/${relative}` })
        // tag::link[]
        const lines = example && fragmentLines(example.contents.toString(), attrs)
        const url = `${repoUrl}/${dir}/${relative}${lines ? `#L${lines[0]}-L${lines[1]}` : ''}`
        return `.link:${url}[\`${shortPath(`${dir}/${relative}`)}\`${lines ? `, строки ${lines[0]}–${lines[1]}` : ''},window=_blank]\n${block}include::example$${root}/${relative}[${attrs}]`
        // end::link[]
      })
      if (linked !== source) page.contents = Buffer.from(linked)
    }
  })
}

// [first, last] 1-based lines between "tag::<name>[]" and "end::<name>[]" for tag=<name>; undefined for a whole file
function fragmentLines (text, attrs) {
  const tag = (attrs.match(/(?:^|,)\s*tag=([^,]+)/) || [])[1]
  if (!tag) return undefined
  const lines = text.split('\n')
  const start = lines.findIndex((l) => l.includes(`tag::${tag}[]`))
  const end = lines.findIndex((l) => l.includes(`end::${tag}[]`))
  return start >= 0 && end > start ? [start + 2, end] : undefined
}

// 14-contracts-grpc/forge-service/src/main/java/de/.../HttpSupplier.java -> 14-contracts-grpc/forge-service/…/HttpSupplier.java
function shortPath (path) {
  const parts = path.split('/')
  return parts.length > 4 ? [parts[0], parts[1], '…', parts[parts.length - 1]].join('/') : path
}
