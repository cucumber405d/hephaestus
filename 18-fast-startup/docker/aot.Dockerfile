# Adds a trained AOT cache (JEP 483/514/515) to an image of jvm.Dockerfile. The cache only works with the same JDK
# and the same classpath as the training run: it was recorded in a container of BASE itself.
# Build context: the directory holding app.aot.
ARG BASE
FROM ${BASE}
ARG JAVA_OPTS=""
ENV JAVA_TOOL_OPTIONS="-XX:+UseG1GC -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError ${JAVA_OPTS} -XX:AOTCache=/app/app.aot"
COPY --chown=1000:1000 app.aot /app/app.aot
