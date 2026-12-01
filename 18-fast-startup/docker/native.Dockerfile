# The catalog as a GraalVM native executable. The jar was built on the host with -Pnative (Spring AOT processing:
# generated bean definitions and the native-image configuration in META-INF/native-image); native-image runs here, so
# no GraalVM is needed on the host. Build context: target/jars.
FROM ghcr.io/graalvm/native-image-community:25 AS build
COPY native.jar /build/app.jar
WORKDIR /build
# Unpacked jar on the classpath: "." carries META-INF/native-image of the AOT step (its native-image.properties name
# the main class and --no-fallback) and the GraalVM reachability metadata of the libraries; JFR is compiled in so
# scripts/jfr.sh can record the native variant too
RUN jar -xf app.jar \
    && native-image --enable-monitoring=jfr \
        -cp ".:BOOT-INF/classes:$(printf '%s:' BOOT-INF/lib/*.jar)" -o /build/catalog

# glibc, no shell, no package manager: the executable needs nothing else
FROM gcr.io/distroless/base-debian12:nonroot
COPY --from=build /build/catalog /app/catalog
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["/app/catalog"]
