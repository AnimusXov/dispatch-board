import { createContext } from 'react';
import type { User } from '../api/types';

export type AuthStatus = 'anonymous' | 'loading' | 'authenticated' | 'error';

export interface AuthContextValue {
  status: AuthStatus;
  user: User | null;
  token: string | null;
  /** Set when the server rejected our token, so the login page can explain why. */
  sessionExpired: boolean;
  login: (username: string, password: string) => Promise<User>;
  logout: () => void;
  retry: () => void;
}

export const AuthContext = createContext<AuthContextValue | null>(null);
