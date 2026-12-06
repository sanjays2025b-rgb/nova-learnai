# N.O.V.A. LearnAI server image. The app is built on the teacher's computer ("Publish to server.bat"), so the
# server only runs it: this works on Oracle's smallest free machines, which are too small to build it.
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home nova
WORKDIR /app
COPY app.jar /app/app.jar
COPY site /app/site
USER nova
ENV FRONTEND_DIST=/app/site
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
