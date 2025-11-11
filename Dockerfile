# --- Build Stage ---
# Use an official Maven image to build the application
FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /app

# Copy the pom.xml and download dependencies
COPY pom.xml .
RUN mvn dependency:go-offline

# Copy the source code and build the application
COPY src ./src
RUN mvn clean package -DskipTests

# --- Run Stage ---
# Use a slim JRE image for the final container
FROM eclipse-temurin:17-jre-focal
WORKDIR /app

# Copy the executable JAR from the builder stage
COPY --from=builder /app/target/*.jar app.jar

# Expose the port the application runs on
EXPOSE 8083

# Set heap limits for the container
ENV JAVA_OPTS="-Xms256m -Xmx512m"

# Command to run the application
ENTRYPOINT ["java", "-jar", "app.jar"]