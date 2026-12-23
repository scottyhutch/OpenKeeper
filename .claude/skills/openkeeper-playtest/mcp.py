#!/usr/bin/env python3
"""Client for the OpenKeeper MCP bridge (the running game, port 7345). Use this, do not write your own.

  mcp.py --list [tool]                  all tools with their arguments (name, type, required, meaning); one tool in full
  mcp.py <tool> '<json args>'           one call, the answer is printed as the game sent it (JSON)
  mcp.py <tool> '{...}' <tool> '{...}'  several calls on ONE connection, in order
  mcp.py -                              calls from stdin, one per line: <tool> <json args>

Arguments are optional ('{}' when left out). Port: MCP_PORT (default 7345). Exit code 1 if a call was a tool error
(also printed as [isError]), 2 if the game is not reachable. The bridge serves one connection at a time and many
requests on it, so give all calls that belong together to one run. To wait for something use the tool level_wait
(untilEvent: "attack", seconds: 20), do not poll in a loop.
"""
import json
import os
import socket
import sys


class Bridge:
    def __init__(self, port):
        try:
            self.sock = socket.create_connection(("localhost", port), timeout=700)
        except OSError as e:
            print("no game listens on localhost:%d (%s). Start it with runWithMcp, see the skill." % (port, e), file=sys.stderr)
            sys.exit(2)
        self.file = self.sock.makefile("rwb")
        self.next_id = 1
        self.request("initialize", {"protocolVersion": "2024-11-05", "capabilities": {},
                                    "clientInfo": {"name": "mcp.py", "version": "1"}})
        self.send({"jsonrpc": "2.0", "method": "notifications/initialized"})

    def send(self, message):
        self.file.write((json.dumps(message) + "\n").encode())
        self.file.flush()

    def request(self, method, params):
        self.next_id += 1
        self.send({"jsonrpc": "2.0", "id": self.next_id, "method": method, "params": params})
        while True:
            line = self.file.readline()
            if not line:
                sys.exit("the game closed the connection")
            line = line.strip()
            if line:
                reply = json.loads(line)
                if reply.get("id") == self.next_id:
                    return reply

    def call(self, tool, arguments):
        """Prints the answer, returns whether the call was ok"""
        reply = self.request("tools/call", {"name": tool, "arguments": arguments})
        if "result" not in reply:
            print(json.dumps(reply.get("error", reply)))
            return False
        for part in reply["result"].get("content", []):
            print(part.get("text", part))
        if reply["result"].get("isError"):
            print("[isError]")
            return False
        return True

    def tools(self):
        return self.request("tools/list", {})["result"]["tools"]


def describe(tool, full):
    schema = tool.get("inputSchema", {})
    required = set(schema.get("required", []))
    properties = schema.get("properties", {})
    names = sorted(properties, key=lambda n: (n not in required, n))
    signature = ", ".join(n if n in required else "[%s]" % n for n in names)
    description = tool.get("description", "")
    print("%s(%s)" % (tool["name"], signature))
    print("    " + (description if full else description.split(". ")[0].rstrip(".") + "."))
    for n in names:
        p = properties[n]
        t = p["type"] if isinstance(p.get("type"), str) else "|".join(p.get("type", ["?"]))
        extra = "".join(" %s=%s" % (k, p[k]) for k in ("minimum", "maximum", "enum") if k in p)
        print("      %s: %s%s%s - %s" % (n, t, " (required)" if n in required else "", extra, p.get("description", "")))


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        print(__doc__)
        return 0
    bridge = Bridge(int(os.environ.get("MCP_PORT", "7345")))
    if argv[0] == "--list":
        tools = bridge.tools()
        if len(argv) > 1:
            tools = [t for t in tools if t["name"] == argv[1]] or sys.exit("no tool '%s'" % argv[1])
        for tool in tools:
            describe(tool, len(argv) > 1)
        return 0
    calls = []
    if argv[0] == "-":
        for line in sys.stdin:
            if line.strip():
                tool, _, rest = line.strip().partition(" ")
                calls.append((tool, rest or "{}"))
    else:
        if len(argv) % 2:
            argv = argv + ["{}"]
        calls = list(zip(argv[0::2], argv[1::2]))
    ok = True
    for tool, text in calls:
        try:
            arguments = json.loads(text)
        except ValueError as e:
            sys.exit("the arguments of %s are not JSON: %s (%s)" % (tool, text, e))
        ok = bridge.call(tool, arguments) and ok
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
