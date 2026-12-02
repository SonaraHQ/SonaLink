FROM gcr.io/distroless/java25-debian13:nonroot

WORKDIR /opt/Lavalink

COPY LavalinkServer/build/libs/SonaLink.jar SonaLink.jar

ENTRYPOINT ["java", "--sun-misc-unsafe-memory-access=allow", "-jar"]

CMD ["SonaLink.jar"]
