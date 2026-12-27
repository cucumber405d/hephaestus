# frozen_string_literal: true

# A chapter starts with a drawing. asciidoctor-pdf keeps a heading together with one line of text, not with a picture:
# the picture went to the next page and left its heading behind. The converter can look ahead ("breakable" on a
# section); this switches it on only where a picture follows the heading, so every other page keeps its layout.
require 'asciidoctor-pdf'

module HeadingPicture
  # No drawing fits into two inches. The look-ahead misses a heading in the last lines of a page: its margin alone
  # opens the next page there, and the converter takes that for a heading that has moved
  TOO_LOW = 144

  def arrange_heading(node, title, opts)
    return super unless node.context == :section && node.blocks.first&.context == :image
    return advance_page if cursor < TOO_LOW

    node.set_option 'breakable'
    super
  end
end

Asciidoctor::PDF::Converter.prepend HeadingPicture
