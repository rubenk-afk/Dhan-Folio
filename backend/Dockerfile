# Build the JAR with Java 21 and run the isolated verification before building this image.
# Pin the approved image digest in your deployment pipeline.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --chown=10001:10001 target/pennypilot-backend-0.0.1-SNAPSHOT.jar /app/app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
