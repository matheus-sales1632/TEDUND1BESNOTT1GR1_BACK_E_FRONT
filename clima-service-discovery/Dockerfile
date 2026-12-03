FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/clima-service-discovery-1.0.0.jar app.jar
EXPOSE 8761
ENTRYPOINT ["java", "-jar", "app.jar"]
