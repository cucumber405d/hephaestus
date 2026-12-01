# The catalog as a GraalVM native executable. The jar was built on the host with -Pnative (Spring AOT processing:
# generated bean definitions and the native-image configuration in META-INF/native-image); native-image runs here, so
# no GraalVM is needed on the host. Build context: target/jars.
FROM ghcr.io/graalvm/native-image-community:25 AS build
COPY native.jar /build/app.jar
WORKDIR /build
# Unpacked jar, but not "." on the classpath: the jar's root holds Spring Boot's launcher, whose nested-jar file
# system provider (META-INF/services) must not end up in the image. Only its META-INF/native-image goes on the
# classpath: the AOT step's native-image.properties (main class, --no-fallback) and the GraalVM reachability metadata
# of the libraries. No trailing ":" either: an empty classpath entry means the working directory, the jar root again.
# JFR is compiled in so scripts/jfr.sh can record the native variant too.
RUN jar -xf app.jar \
    && mkdir -p config/META-INF && cp -r META-INF/native-image config/META-INF/ \
    && native-image --enable-monitoring=jfr --static-nolibc \
        -cp "config:BOOT-INF/classes$(printf ':%s' BOOT-INF/lib/*.jar)" -o /build/catalog

# glibc, no shell, no package manager. The executable is "mostly static" (--static-nolibc): every library but glibc
# is linked in — distroless/base has no zlib, which a dynamically linked native image needs (libz.so.1)
FROM gcr.io/distroless/base-debian12:nonroot
COPY --from=build /build/catalog /app/catalog
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["/app/catalog"]
