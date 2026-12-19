# syntax=docker/dockerfile:1
# Lifeboat image, from the spring pack's build template: build with the JDK, run on the JRE, as non-root, from
# layers ordered least to most often changed.
# Build from the folder that has pom.xml:  docker build -t lifeboat:<git-sha> .
# Run it in the brief's 512 MB:            docker run --memory 512m --memory-swap 512m -e FIREWORKS_API_KEY -p 127.0.0.1:8080:8080 lifeboat:<git-sha>

# ---- build stage: nothing from here reaches the runtime image except the extracted layers
FROM eclipse-temurin:21.0.13.1_2-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B dependency:go-offline
COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B package -DskipTests \
 && java -Djarmode=tools -jar target/lifeboat-*.jar extract --layers --launcher --destination /layers

# ---- runtime stage
FROM eclipse-temurin:21.0.13.1_2-jre
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
# Heap from the container's memory limit, never a fixed -Xmx. 50%, not the template's 75%: in 512 MB, 75% would
# leave about 128 MB for metaspace, threads and buffers, and they need 200-300 MB. G1 explicitly: under 2 CPUs or
# ~1.8 GiB the JVM silently picks SerialGC. Exit on OOM so whatever runs the container starts a clean process.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError"
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
