import { useEffect, useState } from 'react'
import {
  Activity,
  Bell,
  CloudRain,
  Droplets,
  House,
  LayoutDashboard,
  LifeBuoy,
  LogOut,
  Map,
  Menu,
  Radio,
  Settings,
  ShieldAlert,
  UserCheck,
  Waves,
} from 'lucide-react'
import {
  BrowserRouter,
  Navigate,
  NavLink,
  Outlet,
  Route,
  Routes,
  useLocation,
  useNavigate,
  useOutletContext,
} from 'react-router-dom'
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import RainfallAnalysis from './RainfallAnalysis'
import RiverMonitoring from './RiverMonitoring'
import RiskMap from './RiskMap'
import StationMap from './StationMap'
import {
  getAnalyticsSummary,
  getActiveAlerts,
  getDailyRainfall,
  getDistrictDroughtTriggers,
  getMonthlyRainfall,
  getRainfallSummary,
  getRecentDischarge,
} from './apiClient'
import { loadOverviewAlertCount } from './overviewAlerts'
import { AuthProvider } from './auth/AuthContext'
import { useAuth } from './auth/useAuth'
import CheckInPage from './CheckInPage'
import CitizenSosPage from './CitizenSosPage'
import CommandCenterPage from './CommandCenterPage'
import LoginPage from './LoginPage'
import ShelterManagementPage from './ShelterManagementPage'
import DistrictDroughtPage from './DistrictDroughtPage'
import { TriggerDetails, TriggerLegend } from './TriggerUI'
import { triggerFromAlert } from './triggers'
import './App.css'
import './Operations.css'

const navigationItems = [
  { name: 'Overview', path: '/overview', icon: LayoutDashboard, public: true },
  { name: 'Risk Map', path: '/risk-map', icon: Map, public: true },
  { name: 'District drought', path: '/drought', icon: Droplets, public: true },
  { name: 'Rainfall Analysis', path: '/rainfall', icon: CloudRain, public: true },
  { name: 'River Monitoring', path: '/rivers', icon: Waves, public: true },
  { name: 'Alerts & Warnings', path: '/alerts', icon: Bell, public: true },
  { name: 'Request assistance', path: '/citizen/sos', icon: ShieldAlert, public: true },
  { name: 'Check-in lookup', path: '/check-in', icon: UserCheck, public: true },
  { name: 'Shelter management', path: '/shelters/manage', icon: House, roles: ['SHELTER_MANAGER', 'COMMAND_ADMIN'] },
  { name: 'Command center', path: '/command/incidents', icon: LifeBuoy, roles: ['RESCUE_TEAM', 'COMMAND_ADMIN'] },
  { name: 'Settings', path: '/settings', icon: Settings, public: true },
]

const stats = [
  {
    title: 'Monitoring Stations',
    value: 'Loading...',
    detail: 'River monitoring stations',
    icon: Radio,
    color: 'blue',
  },
  {
    title: 'Rainfall Monitoring',
    value: 'Loading...',
    detail: 'Historical rainfall dataset',
    icon: CloudRain,
    color: 'cyan',
  },
  {
    title: 'River Discharge',
    value: 'Loading...',
    detail: 'Historical discharge records',
    icon: Waves,
    color: 'purple',
  },
  {
    title: 'Active Alerts',
    value: 'Loading...',
    detail: 'Loading alert data',
    icon: ShieldAlert,
    color: 'orange',
  },
]

const pageDescriptions = {
  '/overview': 'WORKSPACE / OVERVIEW',
  '/risk-map': 'WORKSPACE / RISK MAP',
  '/drought': 'ANALYSIS / DISTRICT DROUGHT',
  '/rainfall': 'ANALYSIS / RAINFALL',
  '/rivers': 'MONITORING / RIVERS',
  '/alerts': 'WORKSPACE / ALERTS',
  '/citizen/sos': 'PUBLIC / REQUEST ASSISTANCE',
  '/check-in': 'PUBLIC / CHECK-IN',
  '/shelters/manage': 'SHELTER / MANAGEMENT',
  '/command/incidents': 'COMMAND / INCIDENTS',
  '/settings': 'WORKSPACE / SETTINGS',
}

function Sidebar({ activePath, role, isOpen, onNavigate }) {
  const visibleItems = navigationItems.filter(
    (item) => item.public || item.roles?.includes(role),
  )

  return (
    <aside className={`sidebar ${isOpen ? 'sidebar-open' : ''}`}>
      <div className="brand">
        <div className="brand-icon">
          <Activity size={23} />
        </div>
        <div>
          <h2>Disaster<span>AI</span></h2>
          <p>INTELLIGENCE SYSTEM</p>
        </div>
      </div>

      <div className="menu-label">WORKSPACE</div>

      <nav className="navigation" aria-label="Main navigation">
        {visibleItems.map((item) => {
          const Icon = item.icon

          return (
            <NavLink
              key={item.name}
              to={item.path}
              end
              className={({ isActive }) =>
                `nav-item ${isActive || activePath === item.path ? 'active' : ''}`
              }
              onClick={onNavigate}
            >
              <Icon size={19} />
              <span>{item.name}</span>
            </NavLink>
          )
        })}
      </nav>

      <div className="sidebar-bottom">
        <div className="system-status">
          <div className="status-dot" />
          <div>
            <strong>{role ? 'Staff workspace' : 'Public coordination access'}</strong>
            <p>{role ? `Staff role ${role.replaceAll('_', ' ')}` : 'Public access · no account required'}</p>
          </div>
        </div>
        <p className="version">DISASTER INTELLIGENCE AI · v0.1</p>
        {!role && (
          <NavLink className="staff-login-link" to="/login" onClick={onNavigate}>
            Staff login
          </NavLink>
        )}
      </div>
    </aside>
  )
}

function StatCard({ item }) {
  const Icon = item.icon

  return (
    <div className="stat-card">
      <div className={`stat-icon ${item.color}`}>
        <Icon size={22} />
      </div>
      <p className="stat-title">{item.title}</p>
      <h2>{item.value}</h2>
      <p className="stat-detail">{item.detail}</p>
    </div>
  )
}

function AlertsPanel({ overviewAlert }) {
  const isError = overviewAlert?.status === 'error'
  const isLoading = overviewAlert?.status === 'loading'
  const isReady = overviewAlert?.status === 'ready'

  return (
    <article className="panel alerts-panel">
      <div className="panel-heading">
        <div>
          <h3>Alerts</h3>
          <p>
            {isError
              ? overviewAlert.detail
              : isLoading
              ? 'Loading alert data...'
              : overviewAlert.detail || 'Advisory data from public triggers or staff alert list'}
          </p>
        </div>
      </div>
      {isError ? (
        <div className="not-available" role="alert">
          <strong>Data unavailable</strong>
          <p>{overviewAlert.detail}</p>
        </div>
      ) : isLoading ? (
        <div className="not-available" role="status">
          <p>Loading alert data...</p>
        </div>
      ) : isReady ? (
        <div className="alert-summary">
          <p className="alert-value">{overviewAlert.value}</p>
          <p className="alert-detail">{overviewAlert.detail}</p>
        </div>
      ) : (
        <div className="not-available" role="status">
          <p>No alert data available</p>
        </div>
      )}
    </article>
  )
}

function OverviewDashboard({
  summary,
  recentDischarge,
  rainfallSummary,
  monthlyRainfall,
  dailyRainfall,
  apiError,
  overviewAlert,
}) {
  const alertValue = overviewAlert.status === 'error'
    ? 'Data unavailable'
    : overviewAlert.status === 'loading'
      ? 'Loading...'
      : overviewAlert.value

  const actualValues = {
    'Monitoring Stations': summary?.total_stations,
    'Rainfall Monitoring': Number.isFinite(
      rainfallSummary?.average_rainfall_mm,
    )
      ? `${rainfallSummary.average_rainfall_mm.toFixed(2)} mm`
      : 'Loading...',
    'River Discharge': summary?.total_records?.toLocaleString('en-IN'),
    'Active Alerts': alertValue,
  }

  const highestDailyCellRainfall = dailyRainfall.reduce(
    (maximum, item) =>
      Number.isFinite(item.maximum_rainfall_mm)
        ? Math.max(maximum, item.maximum_rainfall_mm)
        : maximum,
    Number.NEGATIVE_INFINITY,
  )

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Disaster Intelligence Dashboard</h2>
          <p>
            Monitor historical environmental observations across Maharashtra.
          </p>
        </div>
        <div className="date-label">
          <Activity size={16} />
          Phase 1 · Historical data
        </div>
      </div>

      <section className="stats-grid">
        {stats.map((item) => (
          <StatCard
            key={item.title}
            item={{
              ...item,
              value: actualValues[item.title] ?? item.value,
              detail:
                item.title === 'Monitoring Stations'
                  ? 'Actual historical stations'
                  : item.title === 'Rainfall Monitoring'
                    ? 'Mean grid-cell rainfall · 2024'
                    : item.title === 'River Discharge'
                      ? 'Historical discharge records'
                      : item.title === 'Active Alerts'
                        ? overviewAlert.detail
                      : item.detail,
            }}
          />
        ))}
      </section>

      <section className="charts-grid">
        <article className="panel chart-panel">
          <div className="panel-heading">
            <div>
              <h3>Rainfall Overview</h3>
              <p>Monthly average daily rainfall · mm · 2024</p>
            </div>
            <div className="panel-icon blue">
              <CloudRain size={20} />
            </div>
          </div>

          <div className="chart-container">
            {monthlyRainfall.length > 0 ? (
              <ResponsiveContainer width="100%" height="100%">
                <AreaChart data={monthlyRainfall}>
                  <defs>
                    <linearGradient
                      id="overviewRainGradient"
                      x1="0"
                      y1="0"
                      x2="0"
                      y2="1"
                    >
                      <stop
                        offset="0%"
                        stopColor="#3182ce"
                        stopOpacity={0.25}
                      />
                      <stop
                        offset="100%"
                        stopColor="#3182ce"
                        stopOpacity={0}
                      />
                    </linearGradient>
                  </defs>
                  <CartesianGrid
                    strokeDasharray="3 3"
                    vertical={false}
                    stroke="#e9eef5"
                  />
                  <XAxis
                    dataKey="month"
                    tickFormatter={(value) =>
                      new Date(`${value}-01T00:00:00`).toLocaleDateString(
                        'en-IN',
                        { month: 'short' },
                      )
                    }
                    axisLine={false}
                    tickLine={false}
                  />
                  <YAxis
                    axisLine={false}
                    tickLine={false}
                    tickFormatter={(value) => `${value} mm`}
                  />
                  <Tooltip
                    formatter={(value) => [
                      `${Number(value).toFixed(2)} mm`,
                      'Average daily rainfall',
                    ]}
                  />
                  <Area
                    type="monotone"
                    dataKey="average_daily_rainfall_mm"
                    stroke="#3182ce"
                    strokeWidth={3}
                    fill="url(#overviewRainGradient)"
                  />
                </AreaChart>
              </ResponsiveContainer>
            ) : (
              <p className="chart-empty">
                {apiError || 'Loading historical rainfall data...'}
              </p>
            )}
          </div>
          <p className="data-source-note">
            IMD RFone 2024 · preliminary rectangular regional selection.
          </p>
          {Number.isFinite(highestDailyCellRainfall) && (
            <div className="observation-dates">
              <span>
                Highest daily grid-cell rainfall:{' '}
                {highestDailyCellRainfall.toFixed(2)} mm
              </span>
              <span>{dailyRainfall.length} daily observations</span>
            </div>
          )}
        </article>

        <article className="panel chart-panel">
          <div className="panel-heading">
            <div>
              <h3>River Discharge</h3>
              <p>Latest recorded observations · m³/s</p>
            </div>
            <div className="panel-icon purple">
              <Droplets size={20} />
            </div>
          </div>

          <div className="chart-container">
            {recentDischarge.length > 0 ? (
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={recentDischarge.map((item) => ({
                    station: item.station,
                    discharge: item.discharge,
                  }))}
                >
                  <CartesianGrid
                    strokeDasharray="3 3"
                    vertical={false}
                    stroke="#e9eef5"
                  />
                  <XAxis
                    dataKey="station"
                    axisLine={false}
                    tickLine={false}
                  />
                  <YAxis axisLine={false} tickLine={false} />
                  <Tooltip />
                  <Bar
                    dataKey="discharge"
                    fill="#8066db"
                    radius={[6, 6, 0, 0]}
                  />
                </BarChart>
              </ResponsiveContainer>
            ) : (
              <p className="chart-empty">
                {apiError || 'Loading historical discharge data...'}
              </p>
            )}
          </div>
          <p className="data-source-note">
            Historical Maharashtra river discharge observations.
          </p>
        </article>
      </section>

      <section className="bottom-grid">
        <article className="panel overview-map-panel">
          <div className="panel-heading">
            <div>
              <h3>Monitoring Network</h3>
              <p>Maharashtra · actual station locations</p>
            </div>
            <div className="panel-icon cyan">
              <Map size={20} />
            </div>
          </div>
          <StationMap />
        </article>

        <AlertsPanel overviewAlert={overviewAlert} />
      </section>
    </div>
  )
}

function AlertsPage() {
  const [alerts, setAlerts] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    getActiveAlerts({ signal: controller.signal })
      .then((result) => setAlerts(Array.isArray(result) ? result : []))
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') {
          setError(requestError.message)
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false)
        }
      })
    return () => controller.abort()
  }, [])

  const triggerAlerts = alerts
    .map((alert) => ({ alert, trigger: triggerFromAlert(alert) }))
    .filter((entry) => entry.trigger)

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Alerts and advisories</h2>
          <p>Active trigger changes from the coordination service.</p>
        </div>
      </div>
      <TriggerLegend />
      <article className="panel alerts-page-panel">
        <div className="panel-heading">
          <div>
            <h3>Active trigger alerts</h3>
            <p>Trigger records include the computed reason values and advisory label.</p>
          </div>
        </div>
        {loading ? (
          <p>Loading active trigger alerts...</p>
        ) : error ? (
          <p className="api-error" role="alert">{error}</p>
        ) : triggerAlerts.length > 0 ? (
          <div className="trigger-alert-list">
            {triggerAlerts.map(({ alert, trigger }) => (
              <TriggerDetails
                key={alert.id}
                trigger={trigger}
                title={alert.title}
              />
            ))}
          </div>
        ) : (
          <p>No active trigger alerts are recorded.</p>
        )}
      </article>
    </div>
  )
}

function SettingsPage({ summary, rainfallSummary, apiConnected, apiError }) {
  const settings = [
    ['Project', 'Disaster Intelligence AI · Phase 1'],
    ['River dataset', summary?.data_source ?? 'Loading dataset metadata'],
    [
      'River observations',
      summary
        ? `${summary.total_records.toLocaleString('en-IN')} records · latest ${new Date(summary.latest_observation).toLocaleDateString('en-IN')}`
        : 'Loading river statistics',
    ],
    [
      'Rainfall dataset',
      rainfallSummary?.data_source ?? 'Loading dataset metadata',
    ],
    [
      'Rainfall coverage',
      rainfallSummary
        ? `${rainfallSummary.year} · ${rainfallSummary.unit} · ${rainfallSummary.grid_dimensions.days} days`
        : 'Loading rainfall statistics',
    ],
    [
      'Geographic selection',
      rainfallSummary?.geographic_selection.description ??
        'Preliminary rectangular Maharashtra-region selection',
    ],
    [
      'API connection',
      apiConnected ? 'Connected to historical-data API' : apiError || 'Connecting',
    ],
    [
      'Technology stack',
      'React · Vite · FastAPI · Pandas · Xarray · Recharts · Leaflet',
    ],
  ]

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Settings &amp; Project Information</h2>
          <p>Read-only project, dataset, and service details.</p>
        </div>
        <span className={`service-label ${apiConnected ? 'connected' : ''}`}>
          {apiConnected ? 'API CONNECTED' : 'API UNAVAILABLE'}
        </span>
      </div>

      <article className="panel settings-panel">
        <dl className="settings-list">
          {settings.map(([label, value]) => (
            <div className="settings-row" key={label}>
              <dt>{label}</dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
      </article>
      <p className="data-source-note">
        This application presents historical observations and educational
        demonstrations; it is not an operational disaster-warning system.
      </p>
    </div>
  )
}

function RequireAuthentication() {
  const { ready, session } = useAuth()
  const location = useLocation()

  if (!ready) {
    return <div className="auth-loading">Restoring your session...</div>
  }
  if (!session) {
    return <Navigate to="/login" replace state={{ from: location }} />
  }
  return <Outlet />
}

function RequireRole({ roles }) {
  const { session } = useAuth()
  const outletContext = useOutletContext()
  if (!roles.includes(session.user.role)) {
    return (
      <div className="page-content">
        <h2>Access restricted</h2>
        <p>Your account role cannot access this page.</p>
      </div>
    )
  }
  return <Outlet context={outletContext} />
}

function OverviewRoute() {
  return <OverviewDashboard {...useOutletContext()} />
}

function RainfallRoute() {
  const { rainfallSummary, monthlyRainfall, dailyRainfall } = useOutletContext()
  return (
    <RainfallAnalysis
      summary={rainfallSummary}
      daily={dailyRainfall}
      monthly={monthlyRainfall}
    />
  )
}

function RiverRoute() {
  const { summary, recentDischarge } = useOutletContext()
  return <RiverMonitoring summary={summary} recentDischarge={recentDischarge} />
}

function SettingsRoute() {
  const { summary, rainfallSummary, apiConnected, apiError } =
    useOutletContext()
  return (
    <SettingsPage
      summary={summary}
      rainfallSummary={rainfallSummary}
      apiConnected={apiConnected}
      apiError={apiError}
    />
  )
}

function AppShell() {
  const { session, sessionError, logout } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const [summary, setSummary] = useState(null)
  const [recentDischarge, setRecentDischarge] = useState([])
  const [rainfallSummary, setRainfallSummary] = useState(null)
  const [monthlyRainfall, setMonthlyRainfall] = useState([])
  const [dailyRainfall, setDailyRainfall] = useState([])
  const [overviewAlert, setOverviewAlert] = useState({
    status: 'loading',
    audience: 'public',
    detail: 'Loading public trigger data',
  })
  const [apiError, setApiError] = useState('')
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)

  const isStaff = Boolean(session)

  useEffect(() => {
    const controller = new AbortController()
    const audience = isStaff ? 'staff' : 'public'

    loadOverviewAlertCount({
      isStaff,
      getActiveAlerts,
      getDistrictDroughtTriggers,
      signal: controller.signal,
    })
      .then((result) => {
        setOverviewAlert({ status: 'ready', audience, ...result })
      })
      .catch((error) => {
        if (error.name !== 'AbortError') {
          setOverviewAlert({
            status: 'error',
            audience,
            detail: audience === 'staff'
              ? 'Staff alert list could not be reached'
              : 'Public trigger data could not be reached',
          })
        }
      })

    return () => controller.abort()
  }, [isStaff])

  useEffect(() => {
    const controller = new AbortController()

    async function fetchDashboardData() {
      try {
        const [riverSummary, discharge, rainSummary, monthly, daily] =
          await Promise.all([
            getAnalyticsSummary({ signal: controller.signal }),
            getRecentDischarge(5, { signal: controller.signal }),
            getRainfallSummary({ signal: controller.signal }),
            getMonthlyRainfall({ signal: controller.signal }),
            getDailyRainfall({ signal: controller.signal }),
          ])
        setSummary(riverSummary)
        setRecentDischarge(discharge)
        setRainfallSummary(rainSummary)
        setMonthlyRainfall(monthly)
        setDailyRainfall(daily)
        setApiError('')
      } catch (error) {
        if (error.name !== 'AbortError') {
          setApiError(error.message)
        }
      }
    }

    fetchDashboardData()
    return () => controller.abort()
  }, [])

  const apiConnected = Boolean(summary && rainfallSummary)
  const activeItem = navigationItems.find(
    (item) => item.path === location.pathname,
  )
  const activePage = activeItem?.name ?? 'Workspace'
  const audience = isStaff ? 'staff' : 'public'
  const visibleOverviewAlert = overviewAlert.audience === audience
    ? overviewAlert
    : {
        status: 'loading',
        audience,
        detail: audience === 'staff'
          ? 'Loading staff alert list'
          : 'Loading public trigger data',
      }
  const dashboardData = {
    summary,
    recentDischarge,
    rainfallSummary,
    monthlyRainfall,
    dailyRainfall,
    apiError,
    overviewAlert: visibleOverviewAlert,
    apiConnected,
  }

  return (
    <div className="app-shell">
      {mobileMenuOpen && (
        <button
          type="button"
          className="sidebar-backdrop"
          aria-label="Close navigation"
          onClick={() => setMobileMenuOpen(false)}
        />
      )}
      <Sidebar
        activePath={location.pathname}
        role={session?.user.role}
        isOpen={mobileMenuOpen}
        onNavigate={() => setMobileMenuOpen(false)}
      />

      <main className="main-content">
        <header className="topbar">
          <div className="page-heading">
            <button
              type="button"
              className="mobile-menu"
              aria-label="Toggle navigation"
              aria-expanded={mobileMenuOpen}
              onClick={() => setMobileMenuOpen((isOpen) => !isOpen)}
            >
              <Menu size={22} />
            </button>
            <div>
              <p className="breadcrumb">
                {pageDescriptions[location.pathname] ?? 'WORKSPACE'}
              </p>
              <h1>{activePage}</h1>
            </div>
          </div>

          <div className="topbar-right">
            {session ? (
              <>
                <span className="role-badge">{session.user.role.replaceAll('_', ' ')}</span>
                <span className="profile-avatar" title={session.user.email}>
                  {session.user.email.slice(0, 2).toUpperCase()}
                </span>
                <button
                  type="button"
                  className="logout-button"
                  onClick={() => {
                    logout()
                    navigate('/login', { replace: true })
                  }}
                >
                  <LogOut size={17} />
                  <span>Sign out</span>
                </button>
              </>
            ) : (
              <NavLink className="staff-login-link" to="/login">
                Staff login
              </NavLink>
            )}
          </div>
        </header>

        <section className="dashboard-body">
          <div className="demo-notice">
            <p>
              <strong>Data transparency:</strong> Historical and live source
              values are identified in their views. Simulated values and
              model-based advisories remain explicitly labelled; this project
              is not a replacement for emergency number 112.
            </p>
          </div>

          {sessionError && (
            <p className="form-error" role="alert">{sessionError}</p>
          )}

          <div className="api-status" role="status">
            <span
              className={`api-dot ${apiConnected ? 'online' : 'offline'}`}
            />
            {apiConnected
              ? 'Connected to historical river and rainfall datasets'
              : apiError || 'Connecting to core-service analytics proxy...'}
          </div>

            <Outlet context={dashboardData} />

          <footer className="footer">
            <span>Disaster Intelligence AI</span>
              <span>Academic project · Coordination and analysis prototype</span>
            <span>
              Weather data by{' '}
              <a
                href="https://open-meteo.com/"
                target="_blank"
                rel="noreferrer"
              >
                Open-Meteo.com
              </a>{' '}
              (
              <a
                href="https://creativecommons.org/licenses/by/4.0/"
                target="_blank"
                rel="noreferrer"
              >
                CC BY 4.0
              </a>
              )
            </span>
            <span>
              District boundaries: geoBoundaries / Pathways Data, 2021
              {' '}(ODbL 1.0); Maharashtra filter: DataMeet India, 2011
              {' '}(CC BY 2.5 India).
            </span>
          </footer>
        </section>
      </main>
    </div>
  )
}

function AppRoutes() {
  const { session } = useAuth()
  const role = session?.user.role
  const loginRedirect = role === 'SHELTER_MANAGER'
    ? '/shelters/manage'
    : role === 'COMMAND_ADMIN' || role === 'RESCUE_TEAM'
      ? '/command/incidents'
      : '/overview'

  return (
    <Routes>
      <Route
        path="/login"
        element={session ? <Navigate to={loginRedirect} replace /> : <LoginPage />}
      />
      <Route element={<AppShell />}>
        <Route index element={<Navigate to="/overview" replace />} />
        <Route path="overview" element={<OverviewRoute />} />
        <Route path="risk-map" element={<RiskMap role={role} />} />
        <Route path="drought" element={<DistrictDroughtPage />} />
        <Route path="rainfall" element={<RainfallRoute />} />
        <Route path="rivers" element={<RiverRoute />} />
        <Route path="alerts" element={<AlertsPage />} />
        <Route path="settings" element={<SettingsRoute />} />
        <Route path="citizen/sos" element={<CitizenSosPage />} />
        <Route path="check-in" element={<CheckInPage />} />
        <Route element={<RequireAuthentication />}>
          <Route element={<RequireRole roles={['SHELTER_MANAGER', 'COMMAND_ADMIN']} />}>
            <Route path="shelters/manage" element={<ShelterManagementPage />} />
          </Route>
          <Route element={<RequireRole roles={['RESCUE_TEAM', 'COMMAND_ADMIN']} />}>
            <Route path="command/incidents" element={<CommandCenterPage />} />
          </Route>
        </Route>
        <Route
          path="*"
          element={
            <div className="page-content">
              <h2>Page not found</h2>
              <p>Choose a public page or sign in with a staff account.</p>
            </div>
          }
        />
      </Route>
      <Route path="*" element={<Navigate to="/overview" replace />} />
    </Routes>
  )
}

function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </BrowserRouter>
  )
}

export default App
