import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './Styling/tokens.css'
import './Styling/utilities.css'
import './Styling/components.css'
import './index.css'
import App from './App.jsx'
import Feed from './Pages/Feed.jsx'
import Profile from './Pages/Profile.jsx'
import Homepage2 from './Pages/Homepage2.jsx'
import CreatePost from './Pages/CreatePost.jsx'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {createBrowserRouter, RouterProvider} from 'react-router-dom'
import SignupPage from './Pages/SignupPage.jsx'
import LoginPage from './Pages/LoginPage.jsx'
import ChooseUsernamePage from './Pages/ChooseUsernamePage.jsx'
import ForgotPasswordPage from './Pages/ForgotPasswordPage.jsx'
import ProtectedRoute from './Components/ProtectedRoute.jsx'
import SessionExpiredDialog from './Components/SessionExpiredDialog.jsx'
import AppShell from './Components/AppShell.jsx'
import Trending from './Pages/Trending.jsx'
import Post from './Pages/Post.jsx'
import PendingFeatures from './Components/PendingFeatures.jsx'
import MessagesPage from './Pages/MessagesPage.jsx'
import SubscriptionPage from './Pages/SubscriptionPage.jsx'
import SellingPage from './Pages/SellingPage.jsx'
import PurchasesPage from './Pages/PurchasesPage.jsx'
import UserSearch from './Pages/UserSearch.jsx'
import PrivacyPage from './Pages/PrivacyPage.jsx'
import TermsPage from './Pages/TermsPage.jsx'
import SellerTermsPage from './Pages/SellerTermsPage.jsx'
import BuyerTermsPage from './Pages/BuyerTermsPage.jsx'
import AdminPage from './Pages/AdminPage.jsx'

const router = createBrowserRouter([
  {
    // Shared wrapper: in-app link navigation, fresh page per address, scroll reset
    element: <AppShell />,
    children: [
      {path: '/', element: <App />},
      {path: 'home', element: <ProtectedRoute><Homepage2 /></ProtectedRoute>},
      {path: 'feed', element: <ProtectedRoute><Feed /></ProtectedRoute>},
      {path: 'trending', element: <ProtectedRoute><Trending /></ProtectedRoute>},
      {path: "/profile/:username", element: <ProtectedRoute><Profile/></ProtectedRoute>},
      {path: 'signup', element: <SignupPage />},
      {path: 'login', element: <LoginPage />},
      {path: 'reserved', element: null}, // drawn by AppShell (before launch)
      {path: 'choose-username', element: <ChooseUsernamePage />},
      {path: 'forgot-password', element: <ForgotPasswordPage />},
      {path: 'terms', element: <TermsPage />},
      {path: 'privacy-policy', element: <PrivacyPage />},
      {path: 'seller-terms', element: <SellerTermsPage />},
      {path: 'buyer-terms', element: <BuyerTermsPage />},
      {path: 'create-post', element: <ProtectedRoute><CreatePost /></ProtectedRoute>},
      {path: "/post/:id", element: <Post/>},
      {path: 'pending-features', element: <ProtectedRoute><PendingFeatures /></ProtectedRoute>},
      {path: 'messages', element: <ProtectedRoute><MessagesPage /></ProtectedRoute>},
      {path: 'subscription', element: <ProtectedRoute><SubscriptionPage /></ProtectedRoute>},
      {path: 'selling', element: <ProtectedRoute><SellingPage /></ProtectedRoute>},
      {path: 'purchases', element: <ProtectedRoute><PurchasesPage /></ProtectedRoute>},
      {path: 'user-search', element: <ProtectedRoute><UserSearch /></ProtectedRoute>},
      {path: 'admin', element: <ProtectedRoute><AdminPage /></ProtectedRoute>},
      {path: '*', element: <h1>404</h1>}
    ],
  },
])
const queryClient = new QueryClient()

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
        <RouterProvider router={router}/>
        <SessionExpiredDialog router={router}/>
    </QueryClientProvider>
  </StrictMode>,
);
