# syntax=docker/dockerfile:1
FROM jenkins/inbound-agent:alpine-jdk25

USER root
RUN apk add --no-cache \
        bash \
        curl \
        docker-cli \
        docker-cli-buildx \
        docker-cli-compose \
        git \
        make \
    && rm -rf /var/cache/apk/*

COPY scripts/agent-entrypoint.sh /usr/local/bin/agent-entrypoint.sh
RUN chmod +x /usr/local/bin/agent-entrypoint.sh

USER jenkins
ENTRYPOINT ["/usr/local/bin/agent-entrypoint.sh"]
