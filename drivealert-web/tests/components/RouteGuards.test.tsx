import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { AuthContext } from '../../src/app/providers/authContext'
import { PortalContext } from '../../src/app/providers/portalContext'
import { AdminRoute, ProtectedRoute, PublicOnlyRoute } from '../../src/app/router/RouteGuards'
import { portalValue, profile } from '../testData'

vi.mock('../../src/repositories/authRepository', () => ({ authRepository: { logout: vi.fn() } }))

function renderGuard(authenticated: boolean, overrides = {}, verified = true) {
  return render(<MemoryRouter initialEntries={['/dashboard']}><AuthContext.Provider value={{ user: authenticated ? ({ uid: profile.uid } as never) : null, loading: false, verified, isAdmin: false, refreshVerification: async () => {} }}><PortalContext.Provider value={portalValue(overrides)}><Routes><Route element={<ProtectedRoute />}><Route path="/dashboard" element={<h1>Private dashboard</h1>} /></Route><Route path="/auth/sign-in" element={<h1>Sign in route</h1>} /></Routes></PortalContext.Provider></AuthContext.Provider></MemoryRouter>)
}

describe('protected route gates', () => {
  it('blocks unverified users even when a profile exists', () => {
    renderGuard(true, {}, false)
    expect(screen.getByRole('heading', { name: 'Verify your email' })).toBeInTheDocument()
    expect(screen.queryByText('Private dashboard')).not.toBeInTheDocument()
  })
  it('keeps unverified users behind the gate before profile loading', () => {
    renderGuard(true, { profile: null, profileStatus: 'idle' }, false)
    expect(screen.getByRole('heading', { name: 'Verify your email' })).toBeInTheDocument()
  })
  it('redirects signed-out users', () => { renderGuard(false, { profile: null, profileStatus: 'idle' }); expect(screen.getByText('Sign in route')).toBeInTheDocument() })
  it('allows Trusted Contact accounts', () => { renderGuard(true); expect(screen.getByText('Private dashboard')).toBeInTheDocument() })
  it('blocks Driver-only accounts without changing their role', () => { renderGuard(true, { profile: { ...profile, userRole: 'DRIVER' } }); expect(screen.getByText('Trusted Contact access required')).toBeInTheDocument() })
  it('blocks deactivated accounts', () => { renderGuard(true, { profile: { ...profile, accountStatus: 'DEACTIVATED' } }); expect(screen.getByText('Account deactivated')).toBeInTheDocument() })
  it('shows an explicit missing-profile state', () => { renderGuard(true, { profile: null, profileStatus: 'ready' }); expect(screen.getByText('Profile not found')).toBeInTheDocument() })
})

function renderAdmin(path: string, isAdmin: boolean, verified = true, authenticated = true) {
  return render(<MemoryRouter initialEntries={[path]}><AuthContext.Provider value={{
    user: authenticated ? ({ uid: 'separate-admin' } as never) : null, loading: false, verified, isAdmin, refreshVerification: async () => {},
  }}><Routes>
    <Route element={<PublicOnlyRoute />}><Route path="/auth/sign-in" element={<h1>Sign in route</h1>} /></Route>
    <Route element={<AdminRoute />}><Route path="/admin" element={<h1>Device directory</h1>} /></Route>
  </Routes></AuthContext.Provider></MemoryRouter>)
}

describe('admin route', () => {
  it('sends verified admins from sign-in to the separate directory without a portal profile', () => {
    renderAdmin('/auth/sign-in', true)
    expect(screen.getByRole('heading', { name: 'Device directory' })).toBeInTheDocument()
  })
  it('denies ordinary users who open an admin URL', () => {
    renderAdmin('/admin', false)
    expect(screen.getByRole('heading', { name: 'Admin access required' })).toBeInTheDocument()
    expect(screen.queryByText('Device directory')).not.toBeInTheDocument()
  })
  it('requires verified email even when the admin flag is present', () => {
    renderAdmin('/admin', true, false)
    expect(screen.getByRole('heading', { name: 'Verify your email' })).toBeInTheDocument()
  })
  it('sends signed-out visitors to sign-in', () => {
    renderAdmin('/admin', false, false, false)
    expect(screen.getByRole('heading', { name: 'Sign in route' })).toBeInTheDocument()
  })
})
