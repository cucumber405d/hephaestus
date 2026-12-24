# Everything docs/start.md asks for, in one image: JDK 25, Docker with Compose, kind, kubectl, Helm, Python with PyYAML,
# shellcheck, Git and the GitHub CLI. Tools come out of their official images, so Renovate sees and updates every version.
# Maven comes with the wrapper of the repository.
FROM docker:29.10.2-dind AS docker
FROM rancher/kubectl:v1.36.2 AS kubectl
FROM alpine/helm:4.3.3 AS helm
FROM koalaman/shellcheck:v0.11.0 AS shellcheck

FROM eclipse-temurin:25-jdk

# renovate: datasource=github-releases depName=kubernetes-sigs/kind
ARG KIND_VERSION=v0.33.0
ARG TARGETARCH

# iptables and pigz are for the Docker daemon, which runs inside (start-docker.sh)
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        bash-completion ca-certificates curl gh git iptables jq less nano openssh-client pigz procps python3 \
        python3-yaml sudo unzip \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL -o /usr/local/bin/kind \
        "https://github.com/kubernetes-sigs/kind/releases/download/${KIND_VERSION}/kind-linux-${TARGETARCH:-amd64}" \
    && chmod 755 /usr/local/bin/kind

COPY --from=docker /usr/local/bin/ /usr/local/bin/
COPY --from=docker /usr/local/libexec/docker/cli-plugins/ /usr/local/libexec/docker/cli-plugins/
COPY --from=kubectl /bin/kubectl /usr/local/bin/kubectl
COPY --from=helm /usr/bin/helm /usr/local/bin/helm
COPY --from=shellcheck /bin/shellcheck /usr/local/bin/shellcheck

# An ordinary user: files made in the container must not belong to root on the host
RUN userdel --remove ubuntu 2>/dev/null || true; \
    groupadd --gid 1000 dev \
    && useradd --uid 1000 --gid dev --shell /bin/bash --create-home dev \
    && groupadd docker && usermod --append --groups docker dev \
    && echo "dev ALL=(ALL) NOPASSWD:ALL" > /etc/sudoers.d/dev \
    && mkdir -p /home/dev/.m2 && chown dev:dev /home/dev/.m2

USER dev
