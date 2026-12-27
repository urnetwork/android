package com.bringyour.network.ui

import kotlinx.serialization.KSerializer

/*
 * Route.fromString's lookup: the route a navigation destination's route string
 * names, from a table, without kotlin-reflect.
 *
 * The lookup used to read Route's sealed subclasses through kotlin-reflect at
 * every destination change, on the main thread. The first read after a process
 * start loads kotlin-reflect and deserializes every route's metadata, which
 * took seconds on slow phones (Play Android vitals, 12-16: ANRs in
 * Route.fromString, cause A21), and once failed outright (an
 * IllegalStateException, 12-01, cause C12).
 *
 * A type-safe destination's route string is its route class's serial name,
 * then its arguments ("/{index}", "?provider={provider}"). The table keys each
 * object route by the serial name its own generated serializer reports, the
 * name Navigation builds the route string from. A route's KClass is never
 * read: its name and subclasses go through kotlin-reflect whenever that is on
 * the class path, as it is in the app.
 *
 * A route added to Route or IntroRoute belongs in objectRoutesByName.
 * RouteLookupTest checks the table against Route's sealed serializer, which
 * lists every subclass. The data class routes (LicenseDetail, ContractStats,
 * TransportSettings, AlarmedDevice, CalendarSetAgain, StorageMove, CloudSetup, CloudMachines) have no one instance: they are
 * not in the table and look up as null, as they did through kotlin-reflect. A string that names no route
 * looks up as null too, never a crash (C12's fallback).
 */

/** The table entry for an object route: its serial name and the object. */
private fun <T : Route> named(route: T, serializer: KSerializer<T>): Pair<String, Route> =
    serializer.descriptor.serialName to route

private val objectRoutesByName: Map<String, Route> = mapOf(
    named(IntroRoute.IntroductionInitial, IntroRoute.IntroductionInitial.serializer()),
    named(IntroRoute.IntroductionUsageBar, IntroRoute.IntroductionUsageBar.serializer()),
    named(IntroRoute.IntroductionComputeBalance, IntroRoute.IntroductionComputeBalance.serializer()),
    named(IntroRoute.IntroductionSettings, IntroRoute.IntroductionSettings.serializer()),
    named(IntroRoute.IntroductionReferral, IntroRoute.IntroductionReferral.serializer()),
    named(IntroRoute.IntroductionQuickConnect, IntroRoute.IntroductionQuickConnect.serializer()),
    named(IntroRoute.IntroductionOffer, IntroRoute.IntroductionOffer.serializer()),
    named(Route.ConnectContainer, Route.ConnectContainer.serializer()),
    named(Route.Connect, Route.Connect.serializer()),
    named(Route.BrowseLocations, Route.BrowseLocations.serializer()),
    named(Route.AccountContainer, Route.AccountContainer.serializer()),
    named(Route.Leaderboard, Route.Leaderboard.serializer()),
    named(Route.Upgrade, Route.Upgrade.serializer()),
    named(Route.GuestConversion, Route.GuestConversion.serializer()),
    named(Route.ChangeToYearly, Route.ChangeToYearly.serializer()),
    named(Route.Account, Route.Account.serializer()),
    named(Route.Support, Route.Support.serializer()),
    named(Route.Profile, Route.Profile.serializer()),
    named(Route.NetworkName, Route.NetworkName.serializer()),
    named(Route.NameRights, Route.NameRights.serializer()),
    named(Route.Sessions, Route.Sessions.serializer()),
    named(Route.ApiKeys, Route.ApiKeys.serializer()),
    named(Route.Settings, Route.Settings.serializer()),
    named(Route.CalendarLinks, Route.CalendarLinks.serializer()),
    named(Route.ConnectedServices, Route.ConnectedServices.serializer()),
    named(Route.AutomaticApprovals, Route.AutomaticApprovals.serializer()),
    named(Route.LastingApprovals, Route.LastingApprovals.serializer()),
    named(Route.Assistants, Route.Assistants.serializer()),
    named(Route.PendingApprovals, Route.PendingApprovals.serializer()),
    named(Route.SettingsToConfirm, Route.SettingsToConfirm.serializer()),
    named(Route.Privacy, Route.Privacy.serializer()),
    named(Route.Disclosures, Route.Disclosures.serializer()),
    named(Route.NoticeSettings, Route.NoticeSettings.serializer()),
    named(Route.OtherDevices, Route.OtherDevices.serializer()),
    named(Route.ManageDevices, Route.ManageDevices.serializer()),
    named(Route.Earnings, Route.Earnings.serializer()),
    named(Route.Top200Sign, Route.Top200Sign.serializer()),
    named(Route.Top200Claim, Route.Top200Claim.serializer()),
    named(Route.BittensorConvert, Route.BittensorConvert.serializer()),
    named(Route.Referrals, Route.Referrals.serializer()),
    named(Route.Widgets, Route.Widgets.serializer()),
    named(Route.BlockedRegions, Route.BlockedRegions.serializer()),
    named(Route.ExcludedExitLocations, Route.ExcludedExitLocations.serializer()),
    named(Route.Vless, Route.Vless.serializer()),
    named(Route.HotspotProxy, Route.HotspotProxy.serializer()),
    named(Route.Developer, Route.Developer.serializer()),
    named(Route.LogViewer, Route.LogViewer.serializer()),
    named(Route.Licenses, Route.Licenses.serializer()),
    named(Route.BalanceCodes, Route.BalanceCodes.serializer()),
    named(Route.SplitRules, Route.SplitRules.serializer()),
    named(Route.AppSplitRules, Route.AppSplitRules.serializer()),
    named(Route.DnsSettings, Route.DnsSettings.serializer()),
    named(Route.ProviderLocations, Route.ProviderLocations.serializer()),
    named(Route.MockLocationGuide, Route.MockLocationGuide.serializer()),
    named(Route.ProviderIdentities, Route.ProviderIdentities.serializer()),
    named(Route.Extenders, Route.Extenders.serializer()),
    named(Route.ShareExtenders, Route.ShareExtenders.serializer()),
    named(Route.ImportExtenders, Route.ImportExtenders.serializer()),
    // the five-tab shell's routes, while the sidecar gate is open (DESIGN-UI.md Tabs)
    named(Route.BurnerContainer, Route.BurnerContainer.serializer()),
    named(Route.BurnerHome, Route.BurnerHome.serializer()),
    named(Route.BotContainer, Route.BotContainer.serializer()),
    named(Route.BotHome, Route.BotHome.serializer()),
    named(Route.BotModels, Route.BotModels.serializer()),
    named(Route.BotModelSettings, Route.BotModelSettings.serializer()),
    named(Route.BotModelTiers, Route.BotModelTiers.serializer()),
    named(Route.BotTuning, Route.BotTuning.serializer()),
    named(Route.BotBalance, Route.BotBalance.serializer()),
    named(Route.SupportConversation, Route.SupportConversation.serializer()),
    named(Route.AccountLeaderboard, Route.AccountLeaderboard.serializer()),
    named(Route.AccountNetwork, Route.AccountNetwork.serializer()),
    named(Route.AccountPages, Route.AccountPages.serializer()),
    named(Route.AccountDomains, Route.AccountDomains.serializer()),
    named(Route.ComputeBalance, Route.ComputeBalance.serializer()),
    named(Route.Team, Route.Team.serializer()),
    named(Route.TeamJoin, Route.TeamJoin.serializer()),
    named(Route.TeamAsk, Route.TeamAsk.serializer()),
    named(Route.Bridge, Route.Bridge.serializer()),
    named(Route.ConnectedApps, Route.ConnectedApps.serializer()),
    named(Route.Applications, Route.Applications.serializer()),
    named(Route.Plans, Route.Plans.serializer()),
    named(Route.Storage, Route.Storage.serializer()),
    named(Route.StoragePairing, Route.StoragePairing.serializer()),
    named(Route.StorageJoin, Route.StorageJoin.serializer()),
    named(Route.StorageBringBack, Route.StorageBringBack.serializer()),
    named(Route.StorageCopies, Route.StorageCopies.serializer()),
    named(Route.OldVersions, Route.OldVersions.serializer()),
    named(Route.UnsentChanges, Route.UnsentChanges.serializer()),
    named(Route.Takeout, Route.Takeout.serializer()),
    named(Route.SetUp, Route.SetUp.serializer()),
    named(Route.Waiting, Route.Waiting.serializer()),
    named(Route.RestoreExport, Route.RestoreExport.serializer()),
    named(Route.LostKeys, Route.LostKeys.serializer()),
    named(Route.RateUrnetwork, Route.RateUrnetwork.serializer()),
)

/**
 * The object route whose destinations `route` names, or null for a data class
 * route or a string that names no route. Only the serial name, before the
 * arguments, is compared, and it must match whole, so a container's route
 * (ConnectContainer, AccountContainer) names the container. Through
 * kotlin-reflect a route matched any name it contained, so a container's route
 * could name Connect or Account instead; no caller tells them apart, since a
 * changed destination is never a graph and AccountScreen selects none of the
 * four.
 */
internal fun routeFromString(route: String): Route? =
    objectRoutesByName[route.substringBefore('/').substringBefore('?')]
