FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace

COPY pom.xml .
COPY config config
COPY app/pom.xml app/pom.xml
COPY llm/pom.xml llm/pom.xml
COPY agent/pom.xml agent/pom.xml
COPY e2e/pom.xml e2e/pom.xml

COPY app/src app/src
COPY llm/src llm/src
COPY agent/src agent/src

RUN mvn -B -DskipTests package \
    && cp app/target/muhurdar-app-*.jar /workspace/app.jar

FROM eclipse-temurin:25-jre
RUN groupadd --system muhurdar && useradd --system --gid muhurdar muhurdar
WORKDIR /app
COPY --from=build --chown=muhurdar:muhurdar /workspace/app.jar /app/app.jar

# The commit that the image was built from; /actuator/info shows it.
ARG APP_VERSION=""
ENV APP_VERSION=$APP_VERSION

USER muhurdar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
