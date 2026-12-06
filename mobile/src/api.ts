import { encode } from 'base-64';

export type Identity = {
  username: string;
  name: string;
  role: 'ADMIN' | 'DISPATCHER' | 'CUSTOMER' | 'COURIER';
};

export type Credentials = {
  username: string;
  password: string;
};

export class ApiError extends Error {
  status?: number;

  constructor(message: string, status?: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

export class BackhaulinApi {
  private readonly baseUrl: string;
  private readonly authorization: string;
  private csrfCookie = '';

  constructor(baseUrl: string, credentials: Credentials) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.authorization = `Basic ${encode(`${credentials.username}:${credentials.password}`)}`;
  }

  async getIdentity(): Promise<Identity> {
    const identity = await this.request<unknown>('/api/auth/me');
    if (typeof identity !== 'object' || identity === null
      || !('username' in identity) || typeof identity.username !== 'string' || !identity.username.trim()
      || !('name' in identity) || typeof identity.name !== 'string'
      || !('role' in identity)
      || (identity.role !== 'ADMIN' && identity.role !== 'DISPATCHER'
        && identity.role !== 'CUSTOMER' && identity.role !== 'COURIER')) {
      throw new ApiError('The server returned an invalid account response. Check that the server address points to a compatible Backhaulin server.');
    }
    return {
      username: identity.username,
      name: identity.name,
      role: identity.role,
    };
  }

  async registerShipper(name: string, email: string, password: string): Promise<void> {
    await this.request('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify({ name, email, password }),
      unauthenticated: true,
    });
  }

  async request<T = unknown>(
    path: string,
    options: RequestInit & { unauthenticated?: boolean } = {},
  ): Promise<T> {
    const { unauthenticated = false, ...fetchOptions } = options;
    const method = (fetchOptions.method ?? 'GET').toUpperCase();
    const headers = new Headers(fetchOptions.headers);
    if (!unauthenticated) headers.set('Authorization', this.authorization);
    if (fetchOptions.body) headers.set('Content-Type', 'application/json');

    if (!['GET', 'HEAD'].includes(method)) {
      const csrfResponse = await fetch(`${this.baseUrl}/api/csrf`, {
        headers: unauthenticated ? {} : { Authorization: this.authorization },
      });
      if (!csrfResponse.ok) {
        throw new ApiError(`Could not obtain security token (HTTP ${csrfResponse.status}).`, csrfResponse.status);
      }
      const csrf = (await csrfResponse.json()) as { token?: string };
      if (!csrf.token) throw new ApiError('The server did not return a security token.');

      const setCookie = csrfResponse.headers.get('set-cookie');
      const cookiePair = setCookie?.split(';', 1)[0]?.trim();
      this.csrfCookie = cookiePair?.startsWith('XSRF-TOKEN=')
        ? cookiePair
        : `XSRF-TOKEN=${encodeURIComponent(csrf.token)}`;
      headers.set('X-XSRF-TOKEN', csrf.token);
      headers.set('Cookie', this.csrfCookie);
    }

    let response: Response;
    try {
      response = await fetch(`${this.baseUrl}${path}`, {
        ...fetchOptions,
        method,
        headers,
      });
    } catch {
      throw new ApiError('Could not reach the server. Check the server address and your connection.');
    }

    if (!response.ok) {
      let message = `Request failed (HTTP ${response.status}).`;
      try {
        const body = (await response.json()) as { error?: string; message?: string };
        message = body.error || body.message || message;
      } catch {
        // Keep the HTTP status message when the server does not return JSON.
      }
      throw new ApiError(message, response.status);
    }

    if (response.status === 204) return undefined as T;
    return (await response.json()) as T;
  }
}
