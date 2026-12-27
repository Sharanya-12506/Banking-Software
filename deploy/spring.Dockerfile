# Builds one Spring Boot service. The build context is the service's own folder (the one holding pom.xml).
# WITH_PYTHON=1 adds python3 for the calculator's report script.
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml ./
RUN mvn -q -B dependency:go-offline || true
COPY src src
RUN mvn -q -B -DskipTests package \
 && cp "$(ls target/*.jar | grep -v -- '-plain.jar' | head -n 1)" /app.jar

FROM eclipse-temurin:21-jre
ARG WITH_PYTHON=0
RUN if [ "$WITH_PYTHON" = "1" ]; then apt-get update && apt-get install -y --no-install-recommends python3 && rm -rf /var/lib/apt/lists/*; fi
WORKDIR /app
COPY --from=build /app.jar app.jar
COPY . /ctx
RUN if [ -d /ctx/scripts ]; then cp -r /ctx/scripts scripts; fi && rm -rf /ctx && mkdir -p reports
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
