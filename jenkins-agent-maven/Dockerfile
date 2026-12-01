# syntax=docker/dockerfile:1
FROM jenkins/inbound-agent:jdk25

USER root
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        curl \
        git \
        maven \
        libfontconfig1 \
        libfreetype6 \
    && rm -rf /var/lib/apt/lists/*

COPY scripts/agent-entrypoint.sh /usr/local/bin/agent-entrypoint.sh
RUN chmod +x /usr/local/bin/agent-entrypoint.sh

USER jenkins
ENTRYPOINT ["/usr/local/bin/agent-entrypoint.sh"]
