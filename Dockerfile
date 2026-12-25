FROM maven:3.9.16-eclipse-temurin-25-alpine AS builder

WORKDIR /build

COPY pom.xml .

RUN mvn dependency:go-offline -B

COPY src ./src

RUN mvn package -DskipTests

FROM tomcat:10.1-jre25-temurin

RUN apt-get update \
    && apt-get -y upgrade \
    && rm -rf /var/lib/apt/lists/* \
    && rm -f /usr/bin/pebble

RUN rm -rf /usr/local/tomcat/webapps/*

RUN groupadd -r -g 10001 appgroup \
         && useradd -r -u 10001 -g appgroup -d /home/app -m -s /usr/sbin/nologin appuser \
         && mkdir -p /home/app/data \
         && chown -R 10001:10001 /home/app /usr/local/tomcat

COPY --from=builder --chown=10001:10001 /build/target/*.war  /usr/local/tomcat/webapps/ROOT.war

USER 10001:10001

ENV CATALINA_OPTS="-Duser.home=/home/app/data"

EXPOSE 8080

VOLUME /home/app/data