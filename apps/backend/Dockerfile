# Multi-Stage-Build für das Backend (Spring Boot 4 / Java 25).
# Build-Kontext: apps/backend   →  docker build -t vacation-planner-backend apps/backend

# ---------- build ----------
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
# Das Basisimage hat weder curl noch wget: der Wrapper lädt die Maven-Distribution mit einem
# selbst kompilierten Java-Programm - in einem einzigen Versuch ohne Wiederholung. Ein Aussetzer
# von Maven Central (HTTP 404 vom CDN für apache-maven-3.9.16-bin.tar.gz) ließ so das Image
# scheitern, obwohl dieselbe Adresse Minuten später wieder erreichbar war. „mvnw -v“ lädt nur
# die Distribution; deshalb bis zu fünf Versuche mit Pause, bevor der Build abbricht.
RUN chmod +x mvnw \
 && ok=0 \
 && for i in 1 2 3 4 5; do \
      if ./mvnw -v; then ok=1; break; fi; \
      if [ "$i" -lt 5 ]; then echo "Maven-Distribution nicht geladen (Versuch $i von 5) - neuer Versuch in 15 s"; sleep 15; fi; \
    done \
 && if [ "$ok" != 1 ]; then echo "Maven-Distribution auch nach 5 Versuchen nicht geladen - Build abgebrochen." >&2; exit 1; fi \
 && ./mvnw -B -q clean package -DskipTests

# ---------- runtime ----------
FROM eclipse-temurin:25-jre
# Version für Fehlerberichte (ADR-0027): der Commit-SHA aus dem Image-Build, damit Sentry
# Regressionen erkennt (ein behobener Fehler, der mit einer neuen Version wiederkommt).
ARG SENTRY_RELEASE=
ENV SENTRY_RELEASE=$SENTRY_RELEASE
WORKDIR /app
# Texterkennung für gescannte Bestätigungen (#114): Tesseract mit Deutsch und Englisch (~40 MB)
RUN apt-get update \
 && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-deu tesseract-ocr-eng \
 && rm -rf /var/lib/apt/lists/*
RUN groupadd -r app && useradd -r -g app -d /app app
COPY --from=build /workspace/bootstrap/target/vacation-planner-bootstrap-*.jar /app/app.jar
USER app
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
