Simple Card Game
================

A simple card game for 2 to 4 players, played on Discord.

LICENSE

GNU LESSER GENERAL PUBLIC LICENSE V3

HOW TO RUN

1.) Create a bot in the Discord Developer Portal (https://discord.com/developers/applications).
    Invite it to your server with the scopes "bot" and "applications.commands".

2.) Build and start (Java 25):

    mvn package
    DISCORD_TOKEN=<your bot token> java -jar target/scg.jar

3.) In a Discord channel type "/scg" and pick the other players.

The rules page runs on http://localhost:8080/.
Saved games go to "backup.dir" (default /tmp/). To use your own config file, start with -Dscg.properties=/path/to/scg.properties.

HOW TO RUN WITH DOCKER

    docker build -t scg .
    docker run -p 8080:8080 -e DISCORD_TOKEN=<your bot token> scg

The public image has the plain cards. Saved games go to /data in the container.

HOW TO DEPLOY (KUBERNETES)

The Helm chart is in helm/scg. oglimmer.sh builds the production image with private card images
and a private theme (from $SCG_PRIVATE_DIR) and installs the chart:

    ./oglimmer.sh seal    # once: store the Discord bot token as a sealed secret
    ./oglimmer.sh build   # build and push the image, restart the pod
    ./oglimmer.sh helm    # install or update the chart
