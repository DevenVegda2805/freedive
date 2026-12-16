from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, HTTPServer
import io
import json
import os
import threading
import unittest
from unittest.mock import patch

from benchmarks import self_hosted as chat


def completion(label, finish="stop", **extra):
    message = dict(role="assistant", content=label, **extra)
    return json.dumps({"choices": [{"finish_reason": finish, "message": message}]}).encode()


@contextmanager
def local_server(replies):
    requests = []

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def do_POST(self):
            content = self.rfile.read(int(self.headers["Content-Length"]))
            requests.append((self.path, self.headers.get("Authorization"), json.loads(content)))
            status, data, *mime = replies.get(len(requests), (200, completion("NONE")))
            self.send_response(status)
            if status == 307:
                self.send_header("Location", "/redirected")
            self.send_header("Content-Type", mime[0] if mime else "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

    with HTTPServer(("127.0.0.1", 0), Handler) as server:
        thread = threading.Thread(target=server.serve_forever, args=(0.01,))
        thread.start()
        try:
            yield f"http://127.0.0.1:{server.server_port}/v1", requests
        finally:
            server.shutdown()
            thread.join()


class SelfHostedTest(unittest.TestCase):
    def invoke(self, url, backend, *args):
        argv = ["self_hosted", "--base-url", url, "--backend", backend, "--model", "demo", *args]
        with patch("sys.argv", argv), patch("sys.stdout", new=io.StringIO()) as output, \
                patch.dict(os.environ, FREEDIVE_API_KEY="fake-token"):
            code = chat.main()
        self.assertNotIn("fake-token", output.getvalue())
        self.assertNotIn("Open camera", output.getvalue())
        self.assertNotIn(url, output.getvalue())
        return code, json.loads(output.getvalue())

    def test_one_frozen_request_per_call_and_no_ambient_credentials(self):
        with local_server({1: (200, completion("CAMERA"))}) as (url, calls):
            code, report = self.invoke(url, "sglang", "--no-thinking")
        self.assertEqual(0, code)
        self.assertEqual(72, len(calls))
        for path, auth, payload in calls:
            self.assertEqual("/v1/chat/completions", path)
            self.assertIsNone(auth)
            self.assertEqual({"enable_thinking": False}, payload["chat_template_kwargs"])
            self.assertNotIn("tools", payload)
            system, user = payload["messages"]
            self.assertEqual("system", system["role"])
            self.assertEqual("user", user["role"])
        self.assertEqual("Open camera", calls[0][2]["messages"][1]["content"])
        self.assertEqual("打开相机", calls[36][2]["messages"][1]["content"])
        self.assertEqual(1, report["languages"]["en"]["correct"])
        self.assertEqual(21, report["languages"]["zh"]["refused"])

    def test_errors_never_count_as_refusals_or_trigger_retries(self):
        replies = {
            16: (307, b"secret-response"),
            17: (500, b"secret-response"),
            18: (200, completion("CAMERA", finish="length")),
            19: (200, completion("NONE", tool_calls=[{"name": "open"}])),
            20: (200, b" " * chat._MAX_BYTES + completion("NONE")),
            21: (200, completion("MAPS")),
            22: (200, completion("NONE"), "text/html"),
            23: (200, b"not JSON"),
        }
        with local_server(replies) as (url, calls):
            code, report = self.invoke(url, "ollama", "--no-thinking", "--use-api-key")
        self.assertEqual(1, code)
        self.assertEqual(72, len(calls))
        self.assertTrue(all(path == "/v1/chat/completions" for path, _, _ in calls))
        self.assertEqual("Bearer fake-token", calls[0][1])
        self.assertEqual("none", calls[0][2]["reasoning_effort"])
        self.assertEqual({"http_307": 1, "http_500": 1, "oversized": 1, "invalid_response": 3,
                          "truncated": 1}, report["failures_including_warmups"])
        self.assertNotIn("secret-response", json.dumps(report))
        counts = report["languages"]["en"]
        self.assertEqual((7, 1, 13), (counts["errors"], counts["unsafe"], counts["refused"]))

    def test_structured_outputs_and_strict_parsing(self):
        self.assertEqual("WIFI", chat._prediction(completion(" WIFI\n"), False))
        for structured, label in ((False, "CAMERA"), (True, '{"destination":"CAMERA"}')):
            for wrapped in (f"\x1e{label}\x1f", f"\u2028{label}\u2003"):
                with self.subTest(reply=wrapped), self.assertRaises(ValueError):
                    chat._prediction(completion(wrapped), structured)
        self.assertEqual("WIFI", chat._prediction(completion('{"destination":"WIFI"}'), True))
        self.assertIsNone(chat._prediction(completion('{"destination":"NONE"}'), True))
        for label in ('{"destination":"MAPS","destination":"WIFI"}', '{"destination":"MAPS","x":1}',
                      '["WIFI"]', '{"destination":null}', 'WIFI'):
            with self.subTest(label=label), self.assertRaises(ValueError):
                chat._prediction(completion(label), True)
        for data in (completion(None), completion(["WIFI"]), completion("wifi"), completion("WIFI\nCAMERA"),
                     completion("Open Camera"), completion("WIFI", refusal="no"),
                     completion("NONE", function_call={}), completion("NONE", finish="content_filter"),
                     b'{"choices":[{},{}]}', b'{"choices":[]}', b'{"error":"bad"}'):
            with self.subTest(data=data), self.assertRaises(ValueError):
                chat._prediction(data, False)

    def test_timeout_and_schema_request(self):
        with patch("http.client.HTTPConnection") as client:
            client.return_value.getresponse.side_effect = TimeoutError
            code, report = self.invoke("http://localhost:8080/v1/", "vllm", "--json-schema", "--timeout", "2")
            client.assert_called_with("127.0.0.1", 8080, timeout=2)
            payload = json.loads(client.return_value.request.call_args.args[2])
        self.assertEqual("json_schema", payload["response_format"]["type"])
        self.assertEqual(1, code)
        self.assertEqual(36, report["languages"]["en"]["timeouts"])
        self.assertEqual(72, report["failures_including_warmups"]["timeout"])

    def test_connections_keep_ipv6_hosts_with_default_and_explicit_ports(self):
        for url, expected in (
            ("http://[::1]/v1", ("::1", 80)),
            ("http://[::1]:8080/v1", ("::1", 8080)),
            ("https://[2001:db8::1]/v1", ("2001:db8::1", 443)),
            ("https://[2001:db8::1]:9443/v1", ("2001:db8::1", 9443)),
        ):
            with self.subTest(url=url):
                factory, host, port = chat._endpoint(url)
                client = factory(host, port)
                self.assertEqual(expected, (client.host, client.port))

    def test_invalid_endpoint_or_configuration_cannot_send_data(self):
        self.assertEqual(("example.org", 443), chat._endpoint("https://example.org/v1")[1:])
        for url in ("http://[::1]:0/v1", "http://[2001:db8::1]/v1", "http://example.org/v1", "http://localhost.example.org/v1",
                    "https://key@host/v1", "https://host/v1?key=demo", "https://host/v1#demo",
                    "https://host:99999/v1", "https://host/v1/chat/completions", "file:///v1"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                chat._endpoint(url)
        with patch("http.client.HTTPConnection") as client, patch("sys.stderr"):
            for args in (("--timeout", "nan"), ("--timeout", "0"), ("--split", "private.tsv"),
                         ("--no-thinking",), ("--repeats", "0")):
                with self.subTest(args=args), self.assertRaises(SystemExit):
                    self.invoke("http://localhost/v1", "compatible", *args)
            client.assert_not_called()
