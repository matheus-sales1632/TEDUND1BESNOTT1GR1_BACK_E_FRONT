FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/clima-cadastro-service-1.0.0.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "app.jar"]
