FROM eclipse-temurin:17-jre

# Static ffmpeg (amd64/arm64) for Azure pronunciation audio conversion. Copied from an image instead of apt-get:
# the Jenkins build runs on the default bridge network, where DNS fails ("Temporary failure resolving archive.ubuntu.com").
COPY --from=mwader/static-ffmpeg:7.1 /ffmpeg /usr/local/bin/ffmpeg

WORKDIR /app

COPY target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
