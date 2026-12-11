FROM eclipse-temurin:25-jre-noble

# Run as non-root user
RUN groupadd -g 322 lavalink && \
    useradd -r -u 322 -g lavalink lavalink

WORKDIR /opt/Lavalink

RUN chown -R lavalink:lavalink /opt/Lavalink

USER lavalink

# A named volume takes over the owner of the directory it is mounted on
RUN mkdir plugins

COPY LavalinkServer/build/libs/SonaLink.jar SonaLink.jar

ENTRYPOINT ["java", "--sun-misc-unsafe-memory-access=allow", "-jar", "SonaLink.jar"]
