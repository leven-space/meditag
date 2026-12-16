import { InventoryDashboard } from './pages/InventoryDashboard'
import { DeviceLogTimeline } from './pages/DeviceLogTimeline'

export default function App() {
  return (
    <main>
      <header>
        <h1>安心药盒 · 家庭药品看板</h1>
        <p>家庭药箱 Agent · M0 数据基座</p>
      </header>
      <InventoryDashboard />
      <DeviceLogTimeline />
    </main>
  )
}
