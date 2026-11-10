# Etapa 1: Compilación
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /app

COPY .mvn/ .mvn
COPY mvnw pom.xml ./
RUN chmod +x ./mvnw

COPY src ./src
RUN ./mvnw clean package -DskipTests -Dspotless.check.skip=true

# Etapa 2: Ejecución
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

COPY --from=build /app/target/easycare-backend-0.0.1-SNAPSHOT.jar app.jar

ENV JAVA_OPTS="-Xmx384m -XX:+UseContainerSupport"
EXPOSE 8090

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
