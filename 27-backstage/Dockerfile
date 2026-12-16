# The Hephaestus portal (27): the backend bundle built by `yarn build:backend` (scripts/build-image.sh runs it in a
# Linux container), plus the catalog and templates of 27 and mkdocs for TechDocs (builder local).
# Adapted from app/packages/backend/Dockerfile (create-app); build context: 27-backstage.
FROM node:24-trixie-slim

RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    --mount=type=cache,target=/var/lib/apt,sharing=locked \
    apt-get update && \
    apt-get install -y --no-install-recommends libsqlite3-dev python3 python3-venv && \
    rm -rf /var/lib/apt/lists/*

# TechDocs with builder "local" runs mkdocs in the backend's container
RUN python3 -m venv /opt/mkdocs && /opt/mkdocs/bin/pip install --no-cache-dir mkdocs-techdocs-core==2.0.0
ENV PATH="/opt/mkdocs/bin:${PATH}"

USER node
WORKDIR /app
COPY --chown=node:node app/.yarn ./.yarn
COPY --chown=node:node app/.yarnrc.yml ./
COPY --chown=node:node app/backstage.json ./
ENV NODE_ENV=production
COPY --chown=node:node app/yarn.lock app/package.json app/packages/backend/dist/skeleton.tar.gz ./
RUN tar xzf skeleton.tar.gz && rm skeleton.tar.gz
RUN --mount=type=cache,target=/home/node/.cache/yarn,sharing=locked,uid=1000,gid=1000 \
    yarn workspaces focus --all --production && rm -rf "$(yarn cache clean)"
COPY --chown=node:node app/packages/backend/dist/bundle.tar.gz app/app-config*.yaml ./
RUN tar xzf bundle.tar.gz && rm bundle.tar.gz
COPY --chown=node:node catalog ./hephaestus/catalog
COPY --chown=node:node templates ./hephaestus/templates
# Inside the catalog directory: a dir: techdocs-ref may not leave the directory of the file that holds the entity
COPY --chown=node:node .build/techdocs ./hephaestus/catalog/techdocs
# Files copied from a Windows checkout arrive executable; the template copies modes into its pull requests
RUN find hephaestus -type f -exec chmod 0644 {} +
CMD ["node", "packages/backend", "--config", "app-config.yaml", "--config", "app-config.production.yaml"]
