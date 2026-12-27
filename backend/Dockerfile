# syntax=docker/dockerfile:1

# Immagine gradle ufficiale con la stessa versione dichiarata in gradle/wrapper/gradle-wrapper.properties
# (9.5.1): il build non deve piu' scaricare la distribuzione dal wrapper, che era il passo piu'
# fragile (services.gradle.org redirige su release-assets.githubusercontent.com e bastava un
# fallimento di DNS dentro il sandbox di build per far cadere tutto).
# Versione e digest fissati: come si aggiornano e' scritto in docker/compose.yml.
FROM gradle:9.5.1-jdk21@sha256:b1210616becadef85acbafeeb09b44bb64f4b982f3d876e7621341125ae3c431 AS build
WORKDIR /app
ENV GRADLE_USER_HOME=/home/gradle/.gradle

COPY . .

# cache mount su GRADLE_USER_HOME: la cache delle dipendenze sopravvive fra un build e l'altro,
# quindi Maven Central viene interrogato una volta sola invece che a ogni build.
RUN --mount=type=cache,target=/home/gradle/.gradle \
    gradle --no-daemon bootJar -x test

FROM eclipse-temurin:21.0.13.1_2-jre-alpine-3.24@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70 AS runtime
WORKDIR /app

# senza root. L'uid e' fisso perche' e' anche il proprietario degli allegati nel volume: se cambia, va cambiato in
# docker/compose.yml
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app \
    && mkdir uploads && chown app:app uploads
USER app

COPY --from=build /app/build/libs/*.jar app.jar

EXPOSE 8080
# senza un limite la JVM prende un quarto della memoria del contenitore e lascia il resto inutilizzato; SerialGC perché su
# un server piccolo gli altri raccoglitori costano più memoria di quella che liberano
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=65", "-XX:+UseSerialGC", "-jar", "app.jar"]
