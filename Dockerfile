# syntax=docker/dockerfile:1
# Production image for Career Radar. Tests run outside the image (./mvnw test).

# ---- Build stage ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src/main/ src/main/
RUN ./mvnw -B -q package -DskipTests && cp target/*.jar /workspace/app.jar

# ---- Runtime stage ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/app.jar /app/app.jar
# The CVs are mounted read-only at /app/cvs at runtime; they are never part of the image.
ENV CAREER_RADAR_CVS_DIR=/app/cvs \
    CAREER_RADAR_HOST=0.0.0.0 \
    CAREER_RADAR_PORT=8095
EXPOSE 8095
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
