FROM azul/zulu-openjdk-alpine:25-jre-headless-latest

RUN apk add --no-cache libgcc

# Run as non-root user
RUN addgroup -g 322 -S lavalink && \
    adduser -u 322 -S lavalink lavalink

WORKDIR /opt/Lavalink

RUN chown -R lavalink:lavalink /opt/Lavalink

USER lavalink

# A named volume takes over the owner of the directory it is mounted on
RUN mkdir plugins

COPY LavalinkServer/build/libs/SonaLink-musl.jar SonaLink.jar

ENTRYPOINT ["java", "--sun-misc-unsafe-memory-access=allow", "-jar", "SonaLink.jar"]
