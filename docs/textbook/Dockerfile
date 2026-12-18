# The textbook toolchain in one image: Antora (site), its Collector and Assembler extensions, asciidoctor-pdf (PDF),
# asciidoctor-kroki (diagrams through the Kroki service of compose.yaml). Nothing is installed on the host.
FROM node:24-bookworm-slim
RUN apt-get update \
    && apt-get install -y --no-install-recommends ruby git ca-certificates curl poppler-utils fonts-noto-core fonts-noto-mono \
    && rm -rf /var/lib/apt/lists/*
RUN gem install --no-document asciidoctor-pdf asciidoctor-kroki
WORKDIR /opt/antora
# asciidoctor-kroki 1.x needs Asciidoctor.js 4; Antora 3 runs Asciidoctor.js 2: the 0.18 line
RUN npm install --no-fund --no-audit @antora/cli@3.1 @antora/site-generator@3.1 @antora/collector-extension@1 \
        @antora/pdf-extension asciidoctor-kroki@0.18.1
# The default UI, fetched once at image build: the site build itself needs no network
RUN curl -fsSL -o /opt/antora/ui-bundle.zip \
        "https://gitlab.com/antora/antora-ui-default/-/jobs/artifacts/HEAD/raw/build/ui-bundle.zip?job=bundle-stable"
ENV PATH=/opt/antora/node_modules/.bin:$PATH \
    NODE_PATH=/opt/antora/node_modules
