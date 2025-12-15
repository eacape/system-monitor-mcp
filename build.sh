#!/bin/bash

# Build the project
echo "Building Linux Monitor MCP Server..."
mvn clean package

if [ $? -eq 0 ]; then
    echo "Build successful! JAR file created at: target/linux-monitor-mcp-1.0.0.jar"
    echo ""
    echo "To run the server:"
    echo "java -jar target/linux-monitor-mcp-1.0.0.jar"
else
    echo "Build failed!"
    exit 1
fi
