# Multi-Stage-Build für das Backend (Spring Boot 4 / Java 25).
# Build-Kontext: apps/backend   →  docker build -t vacation-planner-backend apps/backend

# ---------- build ----------
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
RUN chmod +x mvnw && ./mvnw -B -q clean package -DskipTests

# ---------- runtime ----------
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN groupadd -r app && useradd -r -g app -d /app app
COPY --from=build /workspace/bootstrap/target/vacation-planner-bootstrap-*.jar /app/app.jar
USER app
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
