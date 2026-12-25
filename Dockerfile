# Stage 1: Build the executable JAR using Maven Wrapper
FROM eclipse-temurin:17-jdk AS builder

WORKDIR /build

# Copy Maven wrapper and pom.xml first
COPY mvnw pom.xml ./
COPY .mvn .mvn

RUN chmod +x mvnw && sed -i 's/\r$//' mvnw

# Copy source and package the fat JAR, caching ~/.m2 across builds and retries
COPY src src
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw package -DskipTests -B

# Stage 2: Minimal JRE runtime image
FROM eclipse-temurin:17-jre-alpine AS runtime

WORKDIR /app

# Run as a non-root user
RUN addgroup -S app && adduser -S app -G app

COPY --from=builder --chown=app:app /build/target/*.jar app.jar

USER app

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
