import { afterEach, describe, expect, it, vi } from "vitest";
vi.mock("./session", () => ({ sessionToken: vi.fn(async () => undefined) }));

import { api, ApiError, apiBaseUrl, incidentQueryString } from "./api";
import { sessionToken } from "./session";

function mockFetch(status: number, body: unknown) {
  const fetchMock = vi.fn().mockImplementation(
    async () =>
      new Response(body === undefined ? null : JSON.stringify(body), {
        status,
        headers: { "Content-Type": "application/json" },
      }),
  );
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

describe("apiBaseUrl", () => {
  it("defaults to the local backend", () => {
    vi.stubEnv("OPSPILOT_API_URL", undefined);
    expect(apiBaseUrl()).toBe("http://localhost:8080");
  });

  it("strips trailing slashes from the configured URL", () => {
    vi.stubEnv("OPSPILOT_API_URL", "http://backend:8080//");
    expect(apiBaseUrl()).toBe("http://backend:8080");
  });
});

describe("incidentQueryString", () => {
  it("omits empty values", () => {
    expect(incidentQueryString({ page: 0, size: 20, status: undefined, serviceId: "" })).toBe("?page=0&size=20");
    expect(incidentQueryString({})).toBe("");
  });
});

describe("api", () => {
  it("acts as the signed-in user", async () => {
    const fetchMock = mockFetch(200, []);
    await api.listServices();
    expect(fetchMock.mock.calls[0][1].headers).not.toHaveProperty("Authorization");

    vi.mocked(sessionToken).mockResolvedValueOnce("token-1");
    await api.listServices();
    expect(fetchMock.mock.calls[1][1].headers.Authorization).toBe("Bearer token-1");
  });

  it("sends JSON bodies with the right method and path", async () => {
    vi.stubEnv("OPSPILOT_API_URL", "http://api.test");
    const fetchMock = mockFetch(201, { id: "e1" });

    await api.addEvidence("inc/1", { type: "LOG", content: "boom" });

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("http://api.test/api/v1/incidents/inc%2F1/evidence");
    expect(init.method).toBe("POST");
    expect(init.headers["Content-Type"]).toBe("application/json");
    expect(JSON.parse(init.body)).toEqual({ type: "LOG", content: "boom" });
  });

  it("does not send a body or content type for reads", async () => {
    const fetchMock = mockFetch(200, []);

    await api.listServices();

    const [, init] = fetchMock.mock.calls[0];
    expect(init.method).toBe("GET");
    expect(init.body).toBeUndefined();
    expect(init.headers["Content-Type"]).toBeUndefined();
  });

  it("turns problem details into ApiError", async () => {
    mockFetch(409, { title: "Invalid incident status transition", detail: "Incident cannot transition from OPEN to RESOLVED" });

    const error = await api.transitionIncident("i1", { status: "RESOLVED" }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).status).toBe(409);
    expect((error as ApiError).message).toBe(
      "Invalid incident status transition: Incident cannot transition from OPEN to RESOLVED",
    );
  });

  it("copes with non-JSON error bodies", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("gateway down", { status: 502, statusText: "Bad Gateway" })));

    const error = (await api.getIncident("x").catch((e: unknown) => e)) as ApiError;

    expect(error.status).toBe(502);
    expect(error.title).toBe("Bad Gateway");
  });
});
