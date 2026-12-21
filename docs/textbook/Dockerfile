# The textbook toolchain in one image: Antora (site), its Collector and Assembler extensions, asciidoctor-pdf (PDF),
# asciidoctor-kroki (diagrams through the Kroki service of compose.yaml). Nothing is installed on the host.
# Debian 13 (trixie): Ruby 3.3. Bookworm's Ruby 3.1.2 crashed asciidoctor-pdf at random with internal errors
# (frozen String/Hash, "RSTRING_PTR is returning NULL", SyntaxError while loading a gem)
FROM node:24-trixie-slim
RUN apt-get update \
    && apt-get install -y --no-install-recommends ruby git ca-certificates curl poppler-utils fonts-noto-core fonts-noto-mono \
    && rm -rf /var/lib/apt/lists/*
# Pinned: an unpinned gem install changes the PDF toolchain under the book without a commit
RUN gem install --no-document asciidoctor-pdf:2.3.28 asciidoctor-kroki:2.0.0
WORKDIR /opt/antora
# asciidoctor-kroki 1.x needs Asciidoctor.js 4; Antora 3 runs Asciidoctor.js 2: the 0.18 line
# Antora 3.2: Assembler (the PDF) needs its content catalog API (publishable families); with 3.1 it does nothing
RUN npm install --no-fund --no-audit @antora/cli@3.2 @antora/site-generator@3.2 @antora/collector-extension@1 \
        @antora/pdf-extension@1.0.1 asciidoctor-kroki@0.18.1
# The default UI, fetched once at image build: the site build itself needs no network
RUN curl -fsSL -o /opt/antora/ui-bundle.zip \
        "https://gitlab.com/antora/antora-ui-default/-/jobs/artifacts/HEAD/raw/build/ui-bundle.zip?job=bundle-stable"
ENV PATH=/opt/antora/node_modules/.bin:$PATH \
    NODE_PATH=/opt/antora/node_modules
