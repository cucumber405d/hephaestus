# The catalog on a plain JVM, run from the extracted jar (the layout an AOT cache needs). Also the base of the aot
# variants: scripts/build-images.sh trains a cache in a container of this image and adds it with aot.Dockerfile.
# Build context: target/jars (jars built on the host by scripts/build-images.sh).
FROM eclipse-temurin:25-jdk AS extract
ARG JAR=jvm.jar
COPY ${JAR} /build/app.jar
RUN java -Djarmode=tools -jar /build/app.jar extract --destination /app

FROM eclipse-temurin:25-jre
# G1 pinned: with 2 CPUs and 512 MiB the JVM is not a "server-class machine" and would pick Serial; with Serial and its
# small initial heap the archived heap objects of an AOT cache cannot be loaded ("Try increasing your heap size")
# Extra JVM options baked into the image (aot-spring: -Dspring.aot.enabled=true, which is not an environment variable)
ARG JAVA_OPTS=""
ENV JAVA_TOOL_OPTIONS="-XX:+UseG1GC -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError ${JAVA_OPTS}"
COPY --from=extract /app /app
WORKDIR /app
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
