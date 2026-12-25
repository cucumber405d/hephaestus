# Mermaid wraps every word of a label in a <tspan> of its own. prawn-svg, which draws the diagrams of the PDF, centres each of
# them separately, so the words of a label lie on top of each other. The words are joined before the diagram is drawn; the
# site is not touched. The box under the label of an arrow is half transparent, and the arrow would strike the label through:
# it becomes solid. Loaded by asciidoctor-pdf (-r in antora-assembler*.yml).
require 'prawn-svg'

module HephaestusSvgText
  WORD = %r{<tspan[^>]*\bclass="text-inner-tspan"[^>]*>([^<]*)</tspan>}

  LABEL_BOX = /(\.edgeLabel rect\{)opacity:0?\.5;/

  def initialize(data, *args, **options, &block)
    data = data.gsub(WORD, '\1').gsub(LABEL_BOX, '\1opacity:1;') if data.is_a?(String)
    super(data, *args, **options, &block)
  end
end

Prawn::SVG::Interface.prepend HephaestusSvgText
