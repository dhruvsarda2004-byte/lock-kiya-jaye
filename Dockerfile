# Stage 1: Build the application
FROM maven:3.9-eclipse-temurin-21-alpine AS builder

WORKDIR /build
COPY pom.xml .
COPY src ./src

# Build the JAR with a specific name for the runtime stage
RUN mvn clean package -DskipTests -Djar.finalName=app

# Stage 2: Final runtime image
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app
# Copy the JAR from the builder stage
COPY --from=builder /build/target/app.jar app.jar

# Expose the application port
EXPOSE 8080

# Run the application
ENTRYPOINT ["java", "-jar", "app.jar"]
