import { useSearchParams } from 'react-router-dom'
import { Brand } from '../../components/Brand'

const orderPattern = /^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/

export function SandboxCheckoutReturnPage() {
  const [params] = useSearchParams()
  const order = params.get('order') ?? ''

  return <main className="grid min-h-screen place-items-center bg-ink px-4 py-10 text-primary">
    <section className="surface w-full max-w-md p-6 sm:p-8" aria-labelledby="checkout-return-title">
      <Brand />
      <h1 id="checkout-return-title" className="mt-8 text-2xl font-semibold">Return to DriveAlert</h1>
      <p className="mt-3 text-sm text-secondary">Open the app to check your payment and driver access.</p>
      {orderPattern.test(order) ?
        <a className="mt-6 inline-flex min-h-12 items-center rounded-control border border-border-soft bg-control px-4 text-sm font-semibold hover:bg-strong"
          href={'drivealert://payments/return/' + order}>Open DriveAlert</a> :
        <p className="mt-4 text-sm text-secondary">Open Additional Drivers in the app to check your payment.</p>}
      <p className="mt-4 text-xs text-secondary">Sandbox only. No real money is charged.</p>
    </section>
  </main>
}
