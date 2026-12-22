FROM eclipse-temurin:17-jre
WORKDIR /app
COPY target/marketplace-chats-0.0.1.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
