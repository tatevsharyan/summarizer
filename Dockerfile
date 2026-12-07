# syntax=docker/dockerfile:1

# --- build: compile the jar (tests run outside the image: mvn test) ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests \
    && cp target/summarizer-*.jar /summarizer.jar

# --- run: a JRE and the jar, as a non-root user ---
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home summarizer
COPY --from=build /summarizer.jar /app/summarizer.jar

# Inside a container the API must listen on all interfaces; publish it to the host as
# -p 127.0.0.1:8080:8080 to keep it local, since it has no login.
ENV SERVER_ADDRESS=0.0.0.0
# Mount files to summarize here: -v "$PWD:/data", then pass /data/... or a relative name.
WORKDIR /data
USER summarizer
EXPOSE 8080

# Credentials: pass ANTHROPIC_API_KEY (docker run -e ANTHROPIC_API_KEY ...); never bake it in.
ENTRYPOINT ["java", "-jar", "/app/summarizer.jar"]
CMD ["serve"]
