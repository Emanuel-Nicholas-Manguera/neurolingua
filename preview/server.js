"use strict";

const fs = require("node:fs");
const http = require("node:http");
const path = require("node:path");

const port = 4173;
const page = path.join(__dirname, "index.html");

const server = http.createServer((request, response) => {
  if (request.method !== "GET") {
    response.writeHead(405, { Allow: "GET" });
    response.end("Method not allowed");
    return;
  }

  const pathname = (request.url || "/").split("?")[0];
  if (pathname !== "/" && pathname !== "/index.html") {
    response.writeHead(404);
    response.end("Not found");
    return;
  }

  fs.readFile(page, (error, contents) => {
    if (error) {
      console.error("Could not read the preview page:", error);
      response.writeHead(500);
      response.end("Could not load preview");
      return;
    }

    response.writeHead(200, {
      "Cache-Control": "no-store",
      "Content-Type": "text/html; charset=utf-8",
      "X-Content-Type-Options": "nosniff"
    });
    response.end(contents);
  });
});

server.listen(port, "127.0.0.1", () => {
  console.log(`Neurolingua preview ready at http://localhost:${port}`);
});
