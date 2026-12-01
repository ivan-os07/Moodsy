# Сборка
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -q -DskipTests package

# Запуск
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/target/Moodsy-*.jar app.jar

ENV MOODSY_DB_PATH=/data/moodsy.db
VOLUME ["/data"]

ENTRYPOINT ["java", "-jar", "app.jar"]
