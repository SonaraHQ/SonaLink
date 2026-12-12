FROM gcr.io/distroless/java25-debian13:nonroot

# Creates the plugins directory, a named volume takes over the owner of the directory it is mounted on
WORKDIR /opt/Lavalink/plugins
WORKDIR /opt/Lavalink

COPY LavalinkServer/build/libs/SonaLink.jar SonaLink.jar

ENTRYPOINT ["java", "--sun-misc-unsafe-memory-access=allow", "-jar"]

CMD ["SonaLink.jar"]
